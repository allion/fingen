package com.yoshione.fingen.backup;

import android.content.Context;

import androidx.annotation.NonNull;

import com.evernote.android.job.DailyJob;
import com.evernote.android.job.JobRequest;
import com.yoshione.fingen.BuildConfig;
import com.yoshione.fingen.DBHelper;
import com.yoshione.fingen.FGApplication;

import java.io.File;
import java.io.IOException;
import java.util.concurrent.TimeUnit;

/**
 * Created by slv on 27.10.2017.
 * /
 */

public class BackupJob extends DailyJob {

    public static final String TAG = "job_backup_tag";

    public static int schedule() {
        // schedule between 1 and 6 AM
        return DailyJob.schedule(new JobRequest.Builder(TAG),
                TimeUnit.HOURS.toMillis(1) + TimeUnit.MINUTES.toMillis(00),
                TimeUnit.HOURS.toMillis(6) + TimeUnit.MINUTES.toMillis(00));
    }

    @NonNull
    @Override
    protected DailyJobResult onRunDailyJob(Params params) {
        if (!BuildConfig.FLAVOR.equals("nd")) {
            Context context = FGApplication.getContext();
            try {
                File zip = DBHelper.getInstance(context).backupDB(true);
                if (zip == null) {
                    // Нет доступа к хранилищу — собираем zip во внутреннем кэше
                    zip = DBHelper.getInstance(context).backupDBToCache(false);
                }
                if (zip != null && CloudBackupHelper.getFolderUri(context) != null) {
                    CloudBackupHelper.uploadToCloud(context, zip);
                    File cacheDir = context.getCacheDir();
                    if (zip.getParent() != null && zip.getParent().equals(cacheDir.getPath())) {
                        //noinspection ResultOfMethodCallIgnored
                        zip.delete();
                    }
                }
            } catch (IOException e) {
                e.printStackTrace();
            }
        }
        return DailyJobResult.SUCCESS;
    }
}
