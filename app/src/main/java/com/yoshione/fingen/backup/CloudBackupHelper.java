package com.yoshione.fingen.backup;

import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;

import androidx.preference.PreferenceManager;

import com.yoshione.fingen.FgConst;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * Резервное копирование в облачную папку через SAF (ACTION_OPEN_DOCUMENT_TREE).
 * Работает с Google Диском, Яндекс.Диском и любыми другими провайдерами
 * системного выбора папок — без ключей API и OAuth.
 * Замена удалённой Dropbox-интеграции (SDK 3.0.6 не поддерживает
 * короткоживущие токены, а ключ API был приватным и в сборку не входил).
 */
public class CloudBackupHelper {

    /** Файл в облачной папке: отображаемое имя + document URI. */
    public static class CloudFile {
        public final String name;
        public final Uri uri;

        public CloudFile(String name, Uri uri) {
            this.name = name;
            this.uri = uri;
        }

        @Override
        public String toString() {
            return name;
        }
    }

    public static Uri getFolderUri(Context context) {
        String s = PreferenceManager.getDefaultSharedPreferences(context)
                .getString(FgConst.PREF_CLOUD_BACKUP_FOLDER_URI, null);
        return s == null ? null : Uri.parse(s);
    }

    public static String getFolderName(Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context)
                .getString(FgConst.PREF_CLOUD_BACKUP_FOLDER_NAME, "");
    }

    /** Сохраняет выбранную папку и закрепляет постоянный доступ к ней. */
    public static void setFolder(Context context, Uri treeUri, int flags) {
        if (treeUri == null) return;
        final int takeFlags = flags & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        try {
            context.getContentResolver().takePersistableUriPermission(treeUri, takeFlags);
        } catch (SecurityException ignored) {
        }
        String name = "";
        Cursor c = null;
        try {
            Uri docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri,
                    DocumentsContract.getTreeDocumentId(treeUri));
            c = context.getContentResolver().query(docUri,
                    new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME}, null, null, null);
            if (c != null && c.moveToFirst()) {
                name = c.getString(0);
            }
        } catch (Exception ignored) {
        } finally {
            if (c != null) c.close();
        }
        PreferenceManager.getDefaultSharedPreferences(context).edit()
                .putString(FgConst.PREF_CLOUD_BACKUP_FOLDER_URI, treeUri.toString())
                .putString(FgConst.PREF_CLOUD_BACKUP_FOLDER_NAME, name)
                .apply();
    }

    public static void clearFolder(Context context) {
        Uri treeUri = getFolderUri(context);
        if (treeUri != null) {
            try {
                context.getContentResolver().releasePersistableUriPermission(treeUri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            } catch (Exception ignored) {
            }
        }
        PreferenceManager.getDefaultSharedPreferences(context).edit()
                .remove(FgConst.PREF_CLOUD_BACKUP_FOLDER_URI)
                .remove(FgConst.PREF_CLOUD_BACKUP_FOLDER_NAME)
                .apply();
    }

    /** Копирует zip-файл бэкапа в облачную папку. true = успех. */
    public static boolean uploadToCloud(Context context, File zip) {
        Uri treeUri = getFolderUri(context);
        if (treeUri == null || zip == null) return false;
        try {
            Uri parentDoc = DocumentsContract.buildDocumentUriUsingTree(treeUri,
                    DocumentsContract.getTreeDocumentId(treeUri));
            String name = zip.getName();
            if (name.toLowerCase().endsWith(".zip")) {
                name = name.substring(0, name.length() - 4);
            }
            Uri newDoc = DocumentsContract.createDocument(context.getContentResolver(),
                    parentDoc, "application/zip", name);
            if (newDoc == null) return false;
            try (OutputStream out = context.getContentResolver().openOutputStream(newDoc);
                 InputStream in = new FileInputStream(zip)) {
                byte[] buf = new byte[8192];
                int len;
                while ((len = in.read(buf)) > 0) {
                    out.write(buf, 0, len);
                }
            }
            PreferenceManager.getDefaultSharedPreferences(context).edit()
                    .putLong(FgConst.PREF_SHOW_LAST_SUCCESFUL_BACKUP_TO_CLOUD, new Date().getTime())
                    .apply();
            return true;
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        }
    }

    /** Список zip-файлов в облачной папке, новые первыми. */
    public static List<CloudFile> listBackups(Context context) {
        List<CloudFile> result = new ArrayList<>();
        Uri treeUri = getFolderUri(context);
        if (treeUri == null) return result;
        Cursor c = null;
        try {
            Uri childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri,
                    DocumentsContract.getTreeDocumentId(treeUri));
            c = context.getContentResolver().query(childrenUri,
                    new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                            DocumentsContract.Document.COLUMN_DOCUMENT_ID},
                    null, null, null);
            while (c != null && c.moveToNext()) {
                String name = c.getString(0);
                if (name != null && name.toLowerCase().endsWith(".zip")) {
                    Uri docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, c.getString(1));
                    result.add(0, new CloudFile(name, docUri));
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        } finally {
            if (c != null) c.close();
        }
        return result;
    }

    /** Скачивает файл из облачной папки во внутренний кэш приложения. */
    public static File downloadToCache(Context context, Uri docUri, String name) throws IOException {
        File file = new File(context.getCacheDir(), name);
        try (InputStream in = context.getContentResolver().openInputStream(docUri);
             OutputStream out = new FileOutputStream(file)) {
            byte[] buf = new byte[8192];
            int len;
            while ((len = in.read(buf)) > 0) {
                out.write(buf, 0, len);
            }
        }
        return file;
    }
}
