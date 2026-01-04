package com.zerok.ra;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class MainActivity extends AppCompatActivity {
    private static final int REQUEST_RECORD_AUDIO_PERMISSION = 200;
    private static final int REQUEST_MEDIA_PROJECTION = 201;

    private String[] permissions = {Manifest.permission.RECORD_AUDIO};
    private MediaProjectionManager projectionManager;
    private MediaProjection mediaProjection;
    private AudioCaptureService audioCaptureService;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        projectionManager = (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);

        // 请求录音权限
        ActivityCompat.requestPermissions(this, permissions, REQUEST_RECORD_AUDIO_PERMISSION);

        // 绑定按钮并设置点击事件
        findViewById(R.id.start_capture_button).setOnClickListener(v -> {
            requestMediaProjection();
        });

        findViewById(R.id.stop_capture_button).setOnClickListener(v -> {
            // 停止音频捕获的逻辑
            stopAudioCapture();
        });
    }

    // 添加停止音频捕获的方法
    private void stopAudioCapture() {
        // 如果服务已启动，则停止服务
        if (audioCaptureService != null) {
            audioCaptureService.stopRecording();
        }
        // 或者通过 Intent 停止服务
        // Intent serviceIntent = new Intent(this, AudioCaptureService.class);
        // stopService(serviceIntent);
    }

    private void startAudioCapture(Intent captureResultData) {
        // 修改录音文件保存路径到 sdcard/Record/
        File recordDir = new File(getExternalFilesDir(null), "Record");
        if (!recordDir.exists()) {
            recordDir.mkdirs();
        }
        // 添加时间戳确保文件名唯一
        SimpleDateFormat sdf = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault());
        String timestamp = sdf.format(new Date());
        String outputPath = new File(recordDir, "raCapture_" + timestamp + ".pcm").getAbsolutePath();

        // 启动服务并将结果数据传递给服务
        Intent serviceIntent = new Intent(this, AudioCaptureService.class);
        serviceIntent.putExtra("output_path", outputPath);
        serviceIntent.putExtra("capture_result_data", captureResultData);
        startService(serviceIntent);
    }

    // 开始屏幕捕获授权
    private void requestMediaProjection() {
        Intent captureIntent = projectionManager.createScreenCaptureIntent();
        startActivityForResult(captureIntent, REQUEST_MEDIA_PROJECTION);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_MEDIA_PROJECTION && resultCode == RESULT_OK) {
            // 将结果数据传递给服务，而非直接获取MediaProjection
            startAudioCapture(data);
        }
    }

    // 在 MainActivity 中添加刷新文件列表的方法
    private void refreshRecordedFilesList() {
        // 调用 AudioCaptureService 的 getRecordedFiles 方法
        // 并更新 UI 显示
    }

}
