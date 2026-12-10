package com.sxsy.mobile;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import java.util.List;

public class LogsActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Logs.init(this);
        setContentView(R.layout.activity_logs);

        ((TextView) findViewById(R.id.tvTitle)).setText("签到日志");
        findViewById(R.id.btnBack).setOnClickListener(v -> finish());

        TextView action = findViewById(R.id.btnAction);
        action.setVisibility(View.VISIBLE);
        action.setText("清空");
        action.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("清空日志")
                .setMessage("将删除本机保存的全部签到日志，确定继续吗？")
                .setNegativeButton("取消", null)
                .setPositiveButton("清空", (d, w) -> {
                    Logs.clear();
                    render();
                })
                .show());

        render();
    }

    private void render() {
        LinearLayout container = findViewById(R.id.container);
        View empty = findViewById(R.id.emptyView);
        container.removeAllViews();

        List<Logs.Entry> entries = Logs.load(14);
        if (entries.isEmpty()) {
            empty.setVisibility(View.VISIBLE);
            return;
        }
        empty.setVisibility(View.GONE);

        LayoutInflater inflater = LayoutInflater.from(this);
        String lastDate = null;
        for (Logs.Entry e : entries) {
            if (!e.date.equals(lastDate)) {
                lastDate = e.date;
                View day = inflater.inflate(R.layout.item_log_day, container, false);
                ((TextView) day.findViewById(R.id.tvDate)).setText(e.date + "  " + countLabel(entries, e.date));
                container.addView(day);
            }
            View item = inflater.inflate(R.layout.item_log, container, false);
            View dot = item.findViewById(R.id.dot);
            TextView tvAccount = item.findViewById(R.id.tvAccount);
            TextView tvMessage = item.findViewById(R.id.tvMessage);
            TextView tvTime = item.findViewById(R.id.tvTime);

            tvAccount.setText(e.account.isEmpty() ? "系统" : e.account);
            tvMessage.setText(e.message);
            tvTime.setText(e.time);

            if (Logs.LEVEL_OK.equals(e.level)) {
                dot.setBackgroundResource(R.drawable.bg_dot_ok);
                tvMessage.setTextColor(ContextCompat.getColor(this, R.color.ink_2));
            } else if (Logs.LEVEL_ERR.equals(e.level)) {
                dot.setBackgroundResource(R.drawable.bg_dot_err);
                tvMessage.setTextColor(ContextCompat.getColor(this, R.color.err));
            } else {
                dot.setBackgroundResource(R.drawable.bg_dot);
                tvMessage.setTextColor(ContextCompat.getColor(this, R.color.ink_3));
            }
            container.addView(item);
        }
    }

    private String countLabel(List<Logs.Entry> entries, String date) {
        int ok = 0, err = 0;
        for (Logs.Entry e : entries) {
            if (!e.date.equals(date)) continue;
            if (Logs.LEVEL_OK.equals(e.level)) ok++;
            else if (Logs.LEVEL_ERR.equals(e.level)) err++;
        }
        return "成功 " + ok + " · 失败 " + err;
    }
}
