package com.yoshione.fingen;

import android.content.Context;
import android.util.AttributeSet;
import android.util.Log;

import java.util.LinkedList;

import it.gmariotti.changelibs.library.internal.ChangeLog;
import it.gmariotti.changelibs.library.internal.ChangeLogRecyclerViewAdapter;
import it.gmariotti.changelibs.library.internal.ChangeLogRow;
import it.gmariotti.changelibs.library.parser.XmlParser;
import it.gmariotti.changelibs.library.view.ChangeLogRecyclerView;

/**
 * Показывает из общей истории только записи установленной версии.
 */
public class CurrentVersionChangeLogRecyclerView extends ChangeLogRecyclerView {
    private static final String TAG = "CurrentVersionChangelog";

    public CurrentVersionChangeLogRecyclerView(Context context) {
        super(context);
    }

    public CurrentVersionChangeLogRecyclerView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public CurrentVersionChangeLogRecyclerView(Context context, AttributeSet attrs, int defStyle) {
        super(context, attrs, defStyle);
    }

    @Override
    protected void initAdapter() {
        LinkedList<ChangeLogRow> rows = new LinkedList<>();
        try {
            ChangeLog changeLog = new XmlParser(getContext(), mChangeLogFileResourceId).readChangeLogFile();
            boolean currentVersion = false;
            for (ChangeLogRow row : changeLog.getRows()) {
                if (row.isHeader()) {
                    currentVersion = BuildConfig.VERSION_NAME.equals(row.getVersionName());
                }
                if (currentVersion) {
                    rows.add(row);
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Unable to read current version changelog", e);
        }

        mAdapter = new ChangeLogRecyclerViewAdapter(getContext(), rows);
        mAdapter.setRowLayoutId(mRowLayoutId);
        mAdapter.setRowHeaderLayoutId(mRowHeaderLayoutId);
        setAdapter(mAdapter);
    }
}
