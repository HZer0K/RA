package com.zerok.ra;

import static android.app.Activity.RESULT_OK;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioPlaybackCaptureConfiguration;
import android.media.AudioRecord;
import android.media.MediaPlayer;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.IBinder;
import android.util.Log;

import androidx.core.app.NotificationCompat;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public class AudioCaptureService extends Service {
    private static final String TAG = "AudioCaptureService";
    private MediaProjection mediaProjection;
    private AudioRecord audioRecord;
    private Thread recordingThread;
    private boolean isRecording = false;
    private FileOutputStream outputStream;
    private MediaPlayer mediaPlayer;

    @Override
    public void onCreate() {
        super.onCreate();
        Log.d(TAG, "AudioCaptureService onCreate called");
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Log.d(TAG, "AudioCaptureService onStartCommand called");

        // 创建前台服务通知
        createNotificationChannel();
        startForeground(1, createNotification());

        // 处理传入的意图和参数
        if (intent != null) {
            String outputPath = intent.getStringExtra("output_path");
            Intent captureResultData = intent.getParcelableExtra("capture_result_data");

            if (outputPath != null && captureResultData != null) {
                Log.d(TAG, "Using output path from intent: " + outputPath);
                // 在服务中获取MediaProjection
                MediaProjectionManager projectionManager = (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
                mediaProjection = projectionManager.getMediaProjection(RESULT_OK, captureResultData);

                startRecording(outputPath);
            }
        }
        return START_STICKY;
    }


    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                "AudioCaptureChannel",
                "Audio Capture Service",
                NotificationManager.IMPORTANCE_LOW
            );
            NotificationManager manager = getSystemService(NotificationManager.class);
            manager.createNotificationChannel(channel);
        }
    }

    private Notification createNotification() {
        return new NotificationCompat.Builder(this, "AudioCaptureChannel")
            .setContentTitle("音频录制中")
            .setContentText("正在进行音频录制...")
            .setSmallIcon(android.R.drawable.ic_menu_save) // 正确的系统图标
            .build();
    }

    // 创建AudioPlaybackCaptureConfiguration
    private AudioPlaybackCaptureConfiguration createAudioPlaybackConfig() {
        AudioPlaybackCaptureConfiguration.Builder builder =
            new AudioPlaybackCaptureConfiguration.Builder(mediaProjection);

        // 捕获所有音频播放内容
        builder.addMatchingUsage(AudioAttributes.USAGE_MEDIA);
        builder.addMatchingUsage(AudioAttributes.USAGE_GAME);
        builder.addMatchingUsage(AudioAttributes.USAGE_UNKNOWN);

        return builder.build();
    }

    // 初始化AudioRecord
    private void initAudioRecord() {
        AudioPlaybackCaptureConfiguration config = createAudioPlaybackConfig();

        // 配置AudioRecord参数
        int sampleRate = 44100;
        int channelConfig = AudioFormat.CHANNEL_IN_MONO;
        int audioFormat = AudioFormat.ENCODING_PCM_16BIT;

        int bufferSize = AudioRecord.getMinBufferSize(sampleRate, channelConfig, audioFormat);
        audioRecord = new AudioRecord.Builder()
            .setAudioPlaybackCaptureConfig(config)
            .setAudioFormat(new AudioFormat.Builder()
                .setSampleRate(sampleRate)
                .setEncoding(audioFormat)
                .setChannelMask(channelConfig)
                .build())
            .setBufferSizeInBytes(bufferSize)
            .build();
    }

    // 开始录制
    public void startRecording(String outputPath) {
        Log.d(TAG, "Starting recording to: " + outputPath);
        try {
            // 确保文件路径以 .pcm 结尾
            if (!outputPath.endsWith(".pcm")) {
                outputPath += ".pcm";
            }
            Log.d(TAG, "Final output path: " + outputPath);
            outputStream = new FileOutputStream(outputPath);
            initAudioRecord();

            audioRecord.startRecording();
            isRecording = true;
            Log.d(TAG, "Audio recording started");

            recordingThread = new Thread(new RecordingRunnable());
            recordingThread.start();
        } catch (Exception e) {
            Log.e(TAG, "Error starting recording", e);
            e.printStackTrace();
        }
    }


    // 停止录制
    public void stopRecording() {
        Log.d(TAG, "Stopping recording");
        isRecording = false;
        if (audioRecord != null) {
            audioRecord.stop();
            audioRecord.release();
            audioRecord = null;
        }

        if (outputStream != null) {
            try {
                outputStream.close();
            } catch (IOException e) {
                e.printStackTrace();
            }
        }
    }

    // 录制线程任务
    private class RecordingRunnable implements Runnable {
        @Override
        public void run() {
            byte[] buffer = new byte[1024];
            while (isRecording) {
                int read = audioRecord.read(buffer, 0, buffer.length);
                if (read > 0) {
                    try {
                        outputStream.write(buffer, 0, read);
                    } catch (IOException e) {
                        e.printStackTrace();
                        break;
                    }
                }
            }
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    // 播放录制的音频文件
    public void playRecording(String filePath) {
        if (mediaPlayer != null) {
            if (mediaPlayer.isPlaying()) {
                mediaPlayer.stop();
            }
            mediaPlayer.release();
        }

        mediaPlayer = new MediaPlayer();
        try {
            mediaPlayer.setDataSource(filePath);
            mediaPlayer.prepare();
            mediaPlayer.start();
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    // 暂停播放
    public void pausePlayback() {
        if (mediaPlayer != null && mediaPlayer.isPlaying()) {
            mediaPlayer.pause();
        }
    }

    // 停止播放
    public void stopPlayback() {
        if (mediaPlayer != null) {
            if (mediaPlayer.isPlaying()) {
                mediaPlayer.stop();
            }
            mediaPlayer.release();
            mediaPlayer = null;
        }
    }

    // 检查是否正在播放
    public boolean isPlaying() {
        return mediaPlayer != null && mediaPlayer.isPlaying();
    }

    // 获取音频时长
    public int getDuration(String filePath) {
        if (mediaPlayer != null) {
            return mediaPlayer.getDuration();
        }
        MediaPlayer tempPlayer = new MediaPlayer();
        try {
            tempPlayer.setDataSource(filePath);
            tempPlayer.prepare();
            int duration = tempPlayer.getDuration();
            tempPlayer.release();
            return duration;
        } catch (IOException e) {
            e.printStackTrace();
            return 0;
        }
    }

    // 获取录制的音频文件列表
    public List<String> getRecordedFiles() {
        List<String> recordedFiles = new ArrayList<>();
        File directory = getExternalFilesDir(null);
        Log.d(TAG, "Directory: " + (directory != null ? directory.getAbsolutePath() : "null"));

        if (directory != null && directory.exists()) {
            File[] files = directory.listFiles();
            Log.d(TAG, "Total files: " + (files != null ? files.length : 0));

            if (files != null) {
                for (File file : files) {
                    Log.d(TAG, "File: " + file.getName() + ", isFile: " + file.isFile());
                    if (file.isFile() && (file.getName().endsWith(".pcm") ||
                        file.getName().endsWith(".wav") || file.getName().endsWith(".mp3"))) {
                        recordedFiles.add(file.getAbsolutePath());
                        Log.d(TAG, "Added file: " + file.getAbsolutePath());
                    }
                }
            }
        }
        Log.d(TAG, "Recorded files count: " + recordedFiles.size());
        return recordedFiles;
    }



    // 删除指定音频文件
    public boolean deleteRecording(String filePath) {
        File file = new File(filePath);
        return file.exists() && file.delete();
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        stopRecording();
        stopPlayback();
    }
}

