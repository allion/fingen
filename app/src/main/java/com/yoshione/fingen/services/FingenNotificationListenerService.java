package com.yoshione.fingen.services;

import android.app.Notification;
import android.content.SharedPreferences;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import androidx.preference.PreferenceManager;

import com.yoshione.fingen.FgConst;
import com.yoshione.fingen.dao.SendersDAO;
import com.yoshione.fingen.model.Sender;
import com.yoshione.fingen.model.Sms;
import com.yoshione.fingen.receivers.SMSReceiver;

import java.util.Date;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Слушает push-уведомления банковских приложений и передает их текст
 * в тот же конвейер парсинга, что и СМС ({@link SMSReceiver#parseSMS}).
 *
 * Чтобы уведомления конкретного приложения обрабатывались, в справочнике
 * отправителей должен существовать активный отправитель, у которого в поле
 * "Номер телефона" указано имя пакета приложения (например, ru.sberbankmobile).
 *
 * Сервис активен только когда пользователь выдал приложению доступ
 * к уведомлениям в системных настройках.
 */
public class FingenNotificationListenerService extends NotificationListenerService {

    private static final String TAG = "FgNotifListener";
    /** Окно дедупликации одинаковых уведомлений, мс */
    private static final long DEDUP_WINDOW_MS = 10_000;
    /** Максимальный размер кэша последних уведомлений */
    private static final int DEDUP_CACHE_SIZE = 64;

    private static final Map<String, Long> sRecentNotifications = new LinkedHashMap<>();

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        try {
            if (sbn == null) {
                return;
            }

            SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);
            if (!prefs.getBoolean(FgConst.PREF_LISTEN_PUSH_NOTIFICATIONS, true)) {
                return;
            }

            String packageName = sbn.getPackageName();
            if (packageName == null || packageName.equals(getPackageName())) {
                return;
            }

            Notification notification = sbn.getNotification();
            if (notification == null || notification.extras == null) {
                return;
            }

            // Пропускаем сводки групп - детальные уведомления придут отдельно
            if ((notification.flags & Notification.FLAG_GROUP_SUMMARY) != 0) {
                return;
            }
            // Пропускаем постоянные/прогресс-уведомления
            if (sbn.isOngoing()) {
                return;
            }

            // Быстрая проверка: есть ли отправитель с таким "номером" (именем пакета)
            Sender sender = SendersDAO.getInstance(this).getSenderByPhoneNo(packageName);
            if (sender.getID() < 0 || !sender.getActive()) {
                return;
            }

            String body = extractBody(notification);
            if (body.isEmpty()) {
                return;
            }

            if (isDuplicate(packageName, body)) {
                return;
            }

            Sms sms = new Sms(-1, new Date(), sender.getID(), body);
            new SMSReceiver().parseSMS(getApplicationContext(), sms);
        } catch (Exception e) {
            // Парсинг уведомления не должен ронять сервис
            e.printStackTrace();
        }
    }

    /**
     * Собирает текст уведомления: предпочтительно развернутый текст,
     * затем обычный текст, затем заголовок. Для InboxStyle склеивает строки.
     */
    private String extractBody(Notification notification) {
        StringBuilder sb = new StringBuilder();

        CharSequence bigText = notification.extras.getCharSequence(Notification.EXTRA_BIG_TEXT);
        CharSequence text = notification.extras.getCharSequence(Notification.EXTRA_TEXT);
        CharSequence title = notification.extras.getCharSequence(Notification.EXTRA_TITLE);

        if (bigText != null && bigText.length() > 0) {
            sb.append(bigText);
        } else if (text != null && text.length() > 0) {
            sb.append(text);
        }

        CharSequence[] textLines = notification.extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES);
        if (textLines != null) {
            for (CharSequence line : textLines) {
                if (line != null && line.length() > 0) {
                    if (sb.length() > 0) {
                        sb.append(" ");
                    }
                    sb.append(line);
                }
            }
        }

        if (sb.length() == 0 && title != null) {
            sb.append(title);
        }

        return sb.toString().trim();
    }

    /**
     * Дедупликация: банковские приложения нередко обновляют уведомление
     * несколько раз подряд с тем же текстом.
     */
    private static synchronized boolean isDuplicate(String packageName, String body) {
        long now = System.currentTimeMillis();

        Iterator<Map.Entry<String, Long>> it = sRecentNotifications.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, Long> entry = it.next();
            if (now - entry.getValue() > DEDUP_WINDOW_MS) {
                it.remove();
            }
        }

        String key = packageName + "|" + body;
        if (sRecentNotifications.containsKey(key)) {
            sRecentNotifications.put(key, now);
            return true;
        }

        sRecentNotifications.put(key, now);
        while (sRecentNotifications.size() > DEDUP_CACHE_SIZE) {
            Iterator<String> keyIt = sRecentNotifications.keySet().iterator();
            if (keyIt.hasNext()) {
                keyIt.next();
                keyIt.remove();
            } else {
                break;
            }
        }
        return false;
    }
}
