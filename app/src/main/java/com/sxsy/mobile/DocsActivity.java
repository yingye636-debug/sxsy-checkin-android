package com.sxsy.mobile;

import android.annotation.SuppressLint;
import android.os.Bundle;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

public class DocsActivity extends AppCompatActivity {

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_docs);

        String doc = getIntent().getStringExtra("doc");
        String title = getIntent().getStringExtra("title");
        if (doc == null) doc = "help";
        if (title == null) title = "使用说明";

        ((TextView) findViewById(R.id.tvTitle)).setText(title);
        findViewById(R.id.btnBack).setOnClickListener(v -> finish());

        WebView web = findViewById(R.id.web);
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(false);
        settings.setDefaultTextEncodingName("utf-8");
        settings.setTextZoom(100);
        web.setBackgroundColor(0x00000000);
        web.loadUrl("file:///android_asset/" + doc + ".html");
    }
}
