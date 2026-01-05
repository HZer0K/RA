package com.zerok.ra;

import android.Manifest;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends AppCompatActivity {
    private static final int REQUEST_RECORD_AUDIO_PERMISSION = 200;
    private static final int REQUEST_MEDIA_PROJECTION = 201;
    private RecyclerView recyclerView;
    private AudioFileAdapter audioFileAdapter;
    private List<String> recordedFiles = new ArrayList<>();

    private String[] permissions = {Manifest.permission.RECORD_AUDIO};
    private MediaProjectionManager projectionManager;
    private MediaProjection mediaProjection;
    private AudioCaptureService audioCaptureService;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        // 初始化组件
        projectionManager = (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);

        // 初始化 RecyclerView
        recyclerView = findViewById(R.id.recycler_view_files);
        recyclerView.setLayoutManager(new LinearLayoutManager(this));
        audioFileAdapter = new AudioFileAdapter(recordedFiles, this::playRecordedFile);
        recyclerView.setAdapter(audioFileAdapter);

        // 请求录音权限
        ActivityCompat.requestPermissions(this, permissions, REQUEST_RECORD_AUDIO_PERMISSION);

        // 绑定按钮并设置点击事件
        findViewById(R.id.start_capture_button).setOnClickListener(v -> {
            requestMediaProjection();
        });

        findViewById(R.id.stop_capture_button).setOnClickListener(v -> {
            stopAudioCapture();
        });

        // 初始加载已录制文件
        refreshRecordedFilesList();

        // 注册广播接收器
        IntentFilter filter = new IntentFilter("com.zerok.ra.RECORDED_FILES_UPDATED");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(fileUpdateReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(fileUpdateReceiver, filter);
        }

    }

    // 创建一个广播接收器
    private BroadcastReceiver fileUpdateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            refreshRecordedFilesList();
        }
    };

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

    // 开始音频捕获的方法
    private void startAudioCapture(Intent captureResultData) {
        // 录音文件保存路径到 sdcard/Record/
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
        serviceIntent.putExtra("capture_result_data", captureResultData); // 添加这行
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

    // 添加一个定时刷新或广播接收器来更新文件列表
    private void refreshRecordedFilesList() {
        new Thread(() -> {
            File recordDir = new File(getExternalFilesDir(null), "Record");
            if (recordDir.exists()) {
                File[] files = recordDir.listFiles((dir, name) ->
                    name.endsWith(".wav") || name.endsWith(".mp3"));

                List<String> newFiles = new ArrayList<>();
                if (files != null) {
                    for (File file : files) {
                        newFiles.add(file.getAbsolutePath());
                    }
                }

                // 按修改时间排序
                newFiles.sort((f1, f2) -> {
                    File file1 = new File(f1);
                    File file2 = new File(f2);
                    return Long.compare(file2.lastModified(), file1.lastModified());
                });

                runOnUiThread(() -> {
                    recordedFiles.clear();
                    recordedFiles.addAll(newFiles);
                    audioFileAdapter.notifyDataSetChanged();
                });
            }
        }).start();
    }

    // 播放文件
    private void playRecordedFile(String filePath) {
        // 启动服务播放指定文件
        Intent serviceIntent = new Intent(this, AudioCaptureService.class);
        serviceIntent.putExtra("play_file_path", filePath);
        startService(serviceIntent);
    }

    // 在onDestroy中注销
    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (fileUpdateReceiver != null) {
            unregisterReceiver(fileUpdateReceiver);
        }
    }
}
