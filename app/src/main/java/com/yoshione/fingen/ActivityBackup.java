package com.yoshione.fingen;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.AsyncTask;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Message;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.view.Menu;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;
import androidx.preference.PreferenceManager;

import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.android.material.textfield.TextInputLayout;
import com.yoshione.fingen.backup.CloudBackupHelper;
import com.yoshione.fingen.utils.DateTimeFormatter;
import com.yoshione.fingen.utils.FabMenuController;
import com.yoshione.fingen.utils.FileUtils;
import com.yoshione.fingen.widgets.ToolbarActivity;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import butterknife.BindView;
import butterknife.ButterKnife;
import permissions.dispatcher.NeedsPermission;
import permissions.dispatcher.OnNeverAskAgain;
import permissions.dispatcher.OnPermissionDenied;
import permissions.dispatcher.OnShowRationale;
import permissions.dispatcher.PermissionRequest;
import permissions.dispatcher.RuntimePermissions;

@RuntimePermissions
public class ActivityBackup extends ToolbarActivity {

    private static final String TAG = "ActivityBackup";

    private static final int MSG_SHOW_DIALOG = 0;
    private static final int MSG_DOWNLOAD_FILE = 1;

    private static final int REQUEST_CODE_SELECT_CLOUD_FOLDER = 9378;

    @BindView(R.id.fabBackup)
    FloatingActionButton fabBackup;
    @BindView(R.id.fabRestore)
    FloatingActionButton fabRestore;
    @BindView(R.id.fabRestoreFromDropbox)
    FloatingActionButton fabRestoreFromDropbox;
    @BindView(R.id.fabBackupToOriginDB)
    FloatingActionButton fabBackupToOrigin;
    @BindView(R.id.fabMenuButtonRoot)
    FloatingActionButton fabMenuButtonRoot;
    @BindView(R.id.switchCompatEnablePasswordProtection)
    SwitchCompat mSwitchCompatEnablePasswordProtection;
    @BindView(R.id.editTextPassword)
    EditText mEditTextPassword;
    @BindView(R.id.editTextDropboxAccount)
    EditText mEditTextDropboxAccount;
    @BindView(R.id.textInputLayoutDropboxAccount)
    TextInputLayout mTextInputLayoutDropboxAccount;
    @BindView(R.id.textViewLastBackupToDropbox)
    TextView mTextViewLastBackupToDropbox;
    @BindView(R.id.buttonLogoutFromDropbox)
    Button mButtonLogoutFromDropbox;
    @BindView(R.id.fabBGLayout)
    View fabBGLayout;
    @BindView(R.id.fabBackupLayout)
    LinearLayout mFabBackupLayout;
    @BindView(R.id.fabRestoreLayout)
    LinearLayout mFabRestoreLayout;
    @BindView(R.id.fabRestoreFromDropboxLayout)
    LinearLayout mFabRestoreFromDropboxLayout;
    @BindView(R.id.fabBackupToOriginDBLayout)
    LinearLayout mFabBackupToOriginDBLayout;

    private SharedPreferences prefs;
    private UpdateRwHandler mHandler;
    private FabMenuController mFabMenuController;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ButterKnife.bind(this);
        prefs = PreferenceManager.getDefaultSharedPreferences(getApplicationContext());
        initFabMenu();
        initPasswordProtection();
        initCloudFolder();
        mHandler = new UpdateRwHandler(this);
    }

    @Override
    protected int getLayoutResourceId() {
        return R.layout.activity_backup;
    }

    @Override
    protected String getLayoutTitle() {
        return getString(R.string.ent_backup_data);
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        super.onCreateOptionsMenu(menu);
        menu.findItem(R.id.action_go_home).setVisible(true);
        return true;

    }

    private void initPasswordProtection() {
        mSwitchCompatEnablePasswordProtection.setChecked(prefs.getBoolean("enable_backup_password", false));
        mSwitchCompatEnablePasswordProtection.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton compoundButton, boolean isChecked) {
                String password = prefs.getString("backup_password", "");
                prefs.edit().putBoolean("enable_backup_password", isChecked & !password.isEmpty()).apply();
            }
        });
        mEditTextPassword.setText(prefs.getString("backup_password", ""));
        mEditTextPassword.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence charSequence, int i, int i1, int i2) {

            }

            @Override
            public void onTextChanged(CharSequence charSequence, int i, int i1, int i2) {
                String password = String.valueOf(charSequence);
                prefs.edit().putString("backup_password", password).apply();
                prefs.edit().putBoolean("enable_backup_password", mSwitchCompatEnablePasswordProtection.isChecked()
                        & !password.isEmpty()).apply();
            }

            @Override
            public void afterTextChanged(Editable editable) {

            }
        });
    }

    // Облачная папка (SAF): выбор, сброс, время последнего бэкапа
    private void initCloudFolder() {
        Uri folderUri = CloudBackupHelper.getFolderUri(this);
        mEditTextDropboxAccount.setText(folderUri == null
                ? getString(R.string.msg_cloud_folder_tap_to_select)
                : CloudBackupHelper.getFolderName(this));
        mEditTextDropboxAccount.setOnClickListener(view -> {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            startActivityForResult(intent, REQUEST_CODE_SELECT_CLOUD_FOLDER);
        });
        mButtonLogoutFromDropbox.setVisibility(folderUri == null ? View.GONE : View.VISIBLE);
        mButtonLogoutFromDropbox.setOnClickListener(view -> {
            CloudBackupHelper.clearFolder(this);
            initCloudFolder();
        });
        mFabMenuController.setViewVisibility(mFabRestoreFromDropboxLayout, folderUri == null ? View.GONE : View.VISIBLE);
        initLastCloudBackupField();
    }

    private void initLastCloudBackupField() {
        long dateLong = prefs.getLong(FgConst.PREF_SHOW_LAST_SUCCESFUL_BACKUP_TO_CLOUD, 0);
        String title = getString(R.string.ttl_last_backup_to_cloud);
        if (dateLong == 0) {
            title = String.format("%s -", title);
        } else {
            Date date = new Date(dateLong);
            DateTimeFormatter dtf = DateTimeFormatter.getInstance(this);
            title = String.format("%s %s %s", title, dtf.getDateMediumString(date), dtf.getTimeShortString(date));
        }
        mTextViewLastBackupToDropbox.setText(title);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_CODE_SELECT_CLOUD_FOLDER && resultCode == RESULT_OK && data != null) {
            CloudBackupHelper.setFolder(this, data.getData(), data.getFlags());
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        initCloudFolder();
    }

    // Android 11+: runtime-разрешения на storage не действуют — просим "Все файлы" через настройки
    private void runStorageAction(Runnable directAction, Runnable dispatcherAction) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (FileUtils.ensureStorageAccess(this)) {
                directAction.run();
            }
        } else {
            dispatcherAction.run();
        }
    }

    private void initFabMenu() {
        mFabMenuController = new FabMenuController(fabMenuButtonRoot, fabBGLayout, this, mFabBackupLayout, mFabRestoreLayout, mFabRestoreFromDropboxLayout, mFabBackupToOriginDBLayout);
        fabBackup.setOnClickListener(v -> {
            runStorageAction(this::backupDB, () -> ActivityBackupPermissionsDispatcher.backupDBWithPermissionCheck(ActivityBackup.this));
            mFabMenuController.closeFABMenu();
        });
        fabRestore.setOnClickListener(v -> {
            runStorageAction(this::restoreDB, () -> ActivityBackupPermissionsDispatcher.restoreDBWithPermissionCheck(ActivityBackup.this));
            mFabMenuController.closeFABMenu();
        });
        fabRestoreFromDropbox.setOnClickListener(v -> {
            // Восстановление из облака не требует доступа к хранилищу
            restoreDBFromCloud();
            mFabMenuController.closeFABMenu();
        });
        fabBackupToOrigin.setOnClickListener(v -> {
            runStorageAction(this::backupToOriginDB, () -> ActivityBackupPermissionsDispatcher.backupToOriginDBWithPermissionCheck(ActivityBackup.this));
            mFabMenuController.closeFABMenu();
        });
    }

    @Override
    public void onBackPressed() {
        if (mFabMenuController.isFABOpen()) {
            mFabMenuController.closeFABMenu();
        } else {
            super.onBackPressed();
        }
    }

    @NeedsPermission({Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE})
    void backupDB() {
        try {
            File zip = DBHelper.getInstance(getApplicationContext()).backupDB(true);
            if (CloudBackupHelper.getFolderUri(this) != null) {
                uploadZipToCloud(zip);
            } else if (zip != null) {
                Toast.makeText(ActivityBackup.this, "File saved successfully", Toast.LENGTH_SHORT).show();
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    // Выгрузка бэкапа в облачную папку; если локальный zip не создан
    // (нет доступа к хранилищу) — собираем zip во внутреннем кэше
    private void uploadZipToCloud(final File localZip) {
        AsyncTask.execute(() -> {
            boolean fromCache = localZip == null;
            File zip = localZip;
            boolean ok = false;
            try {
                if (zip == null) {
                    zip = DBHelper.getInstance(getApplicationContext()).backupDBToCache(false);
                }
                ok = zip != null && CloudBackupHelper.uploadToCloud(getApplicationContext(), zip);
            } catch (IOException e) {
                e.printStackTrace();
            }
            if (fromCache && zip != null) {
                //noinspection ResultOfMethodCallIgnored
                zip.delete();
            }
            final boolean success = ok;
            runOnUiThread(() -> {
                Toast.makeText(ActivityBackup.this, success ? R.string.msg_backup_uploaded_to_cloud : R.string.msg_cloud_backup_failed, Toast.LENGTH_SHORT).show();
                if (success) {
                    initLastCloudBackupField();
                }
            });
        });
    }

    @NeedsPermission({Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE})
    void restoreDB() {
        new FileSelectDialog(this).showSelectBackupDialog();
    }

    // Список zip-файлов облачной папки; диалог выбора — в UpdateRwHandler
    void restoreDBFromCloud() {
        Thread t = new Thread(() -> {
            List<CloudBackupHelper.CloudFile> items = CloudBackupHelper.listBackups(getApplicationContext());
            mHandler.sendMessage(mHandler.obtainMessage(MSG_SHOW_DIALOG, items));
        });
        t.start();
    }

    @NeedsPermission({Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE})
    void backupToOriginDB() {
        try {
            File zip = DBHelper.getInstance(getApplicationContext()).backupToOriginDB(true);
            if (CloudBackupHelper.getFolderUri(this) != null) {
                uploadZipToCloud(zip);
            } else if (zip != null) {
                Toast.makeText(ActivityBackup.this, "File saved successfully", Toast.LENGTH_SHORT).show();
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        // NOTE: delegate the permission handling to generated method
        ActivityBackupPermissionsDispatcher.onRequestPermissionsResult(this, requestCode, grantResults);
    }

    @OnShowRationale({Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE})
    void showRationaleForContact(PermissionRequest request) {
        // NOTE: Show a rationale to explain why the permission is needed, e.g. with a dialog.
        // Call proceed() or cancel() on the provided PermissionRequest to continue or abort
        showRationaleDialog(R.string.msg_permission_rw_external_storage_rationale, request);
    }

    @OnPermissionDenied({Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE})
    void onCameraDenied() {
        // NOTE: Deal with a denied permission, e.g. by showing specific UI
        // or disabling certain functionality
        Toast.makeText(this, R.string.msg_permission_rw_external_storage_denied, Toast.LENGTH_SHORT).show();
    }

    @OnNeverAskAgain({Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE})
    void onCameraNeverAskAgain() {
        Toast.makeText(this, R.string.msg_permission_rw_external_storage_never_askagain, Toast.LENGTH_SHORT).show();
    }

    private void showRationaleDialog(@StringRes int messageResId, final PermissionRequest request) {
        new AlertDialog.Builder(this)
                .setPositiveButton(R.string.act_next, (dialog, which) -> request.proceed())
                .setNegativeButton(android.R.string.cancel, (dialog, which) -> request.cancel())
                .setCancelable(false)
                .setMessage(R.string.msg_permission_rw_external_storage_rationale)
                .show();
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            ActivityBackupPermissionsDispatcher.checkPermissionsWithPermissionCheck(this);
        }
    }

    @NeedsPermission({Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE})
    void checkPermissions() {
        Log.d(TAG, "Check permissions");
    }

    private static class UpdateRwHandler extends Handler {
        WeakReference<ActivityBackup> mActivity;

        UpdateRwHandler(ActivityBackup activity) {
            mActivity = new WeakReference<>(activity);
        }

        @Override
        public void handleMessage(Message msg) {
            final ActivityBackup activity = mActivity.get();
            if (activity.isFinishing()) return;
//            if (activity == null) return;
            switch (msg.what) {
                case MSG_SHOW_DIALOG:
                    AlertDialog.Builder builderSingle = new AlertDialog.Builder(activity);
                    builderSingle.setTitle(activity.getResources().getString(R.string.ttl_select_db_file));

                    final ArrayAdapter<CloudBackupHelper.CloudFile> arrayAdapter = new ArrayAdapter<>(activity, android.R.layout.select_dialog_singlechoice);
                    arrayAdapter.addAll((List<CloudBackupHelper.CloudFile>) msg.obj);

                    builderSingle.setNegativeButton(
                            activity.getResources().getString(android.R.string.cancel),
                            (dialog, which) -> dialog.dismiss());

                    builderSingle.setAdapter(arrayAdapter, (dialog, which) -> {
                        ListView lw = ((AlertDialog) dialog).getListView();
                        final CloudBackupHelper.CloudFile item = (CloudBackupHelper.CloudFile) lw.getAdapter().getItem(which);
                        Thread thread = new Thread(() -> {
                            try {
                                File file = CloudBackupHelper.downloadToCache(activity, item.uri, item.name);
                                activity.mHandler.sendMessage(activity.mHandler.obtainMessage(MSG_DOWNLOAD_FILE, file));
                            } catch (IOException e) {
                                e.printStackTrace();
                            }
                        });
                        thread.start();
                    });
                    builderSingle.show();
                    break;
                case MSG_DOWNLOAD_FILE:
                    try {
                        DBHelper.getInstance(activity).showRestoreDialog(((File) msg.obj).getCanonicalPath(), activity);
                    } catch (IOException e) {
                        e.printStackTrace();
                    }
            }

        }
    }

    private class FileSelectDialog {
        final AppCompatActivity activity;

        FileSelectDialog(AppCompatActivity activity) {
            this.activity = activity;
        }

        void showSelectBackupDialog() {
            AlertDialog.Builder builderSingle = new AlertDialog.Builder(activity);
            builderSingle.setTitle(activity.getResources().getString(R.string.ttl_select_db_file));

            List<File> files = FileUtils.getListFiles(getApplicationContext(), new File(FileUtils.getExtFingenBackupFolder()), ".zip");
            List<String> names = new ArrayList<>();
            String path;
            for (int i = files.size() - 1; i >= 0; i--) {
                path = files.get(i).toString();
                names.add(path.substring(path.lastIndexOf("/") + 1));
            }

            final ArrayAdapter<String> arrayAdapter = new ArrayAdapter<>(activity, android.R.layout.select_dialog_singlechoice);
            arrayAdapter.addAll(names);

            builderSingle.setNegativeButton(
                    activity.getResources().getString(android.R.string.cancel),
                    (dialog, which) -> dialog.dismiss());

            builderSingle.setAdapter(arrayAdapter, (dialog, which) -> {
                ListView lw = ((AlertDialog) dialog).getListView();
                String fileName = (String) lw.getAdapter().getItem(which);
                DBHelper.getInstance(activity).showRestoreDialog(FileUtils.getExtFingenBackupFolder() + fileName, activity);
            });
            builderSingle.show();
        }
    }
}
