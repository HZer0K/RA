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
import java.io.RandomAccessFile;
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

        if (intent != null) {
            String action = intent.getAction();

            if ("GET_RECORDED_FILES".equals(action)) {
                // 返回录制文件列表的逻辑可以在这里处理
                return START_NOT_STICKY;
            }

            String outputPath = intent.getStringExtra("output_path");
            Intent captureResultData = intent.getParcelableExtra("capture_result_data");
            String playFilePath = intent.getStringExtra("play_file_path");

            if (playFilePath != null) {
                // 播放指定文件
                playRecording(playFilePath);
                return START_NOT_STICKY; // 不要持久化服务
            }

            if (outputPath != null && captureResultData != null) {
                // 创建前台服务通知
                createNotificationChannel();
                startForeground(1, createNotification());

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
        int channelConfig = AudioFormat.CHANNEL_IN_STEREO;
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
            // 确保文件路径以 .wav 结尾
            if (!outputPath.endsWith(".wav")) {
                outputPath = outputPath.replace(".pcm", ".wav");
                if (!outputPath.endsWith(".wav")) {
                    outputPath += ".wav";
                }
            }
            Log.d(TAG, "Final output path: " + outputPath);

            File outputFile = new File(outputPath);
            if (!outputFile.getParentFile().exists()) {
                outputFile.getParentFile().mkdirs();
            }

            outputStream = new FileOutputStream(outputPath);

            // 先写入 WAV 头部（暂时写入占位符，稍后更新）
            writeWavHeader(outputStream, 0, 44100, 2, 16); // 44.1kHz, 单声道, 16位

            initAudioRecord();

            audioRecord.startRecording();
            isRecording = true;
            Log.d(TAG, "Audio recording started");

            recordingThread = new Thread(new RecordingRunnable(outputPath));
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
        private String outputPath;

        public RecordingRunnable(String outputPath) {
            this.outputPath = outputPath;
        }

        @Override
        public void run() {
            byte[] buffer = new byte[1024];
            long totalRead = 0;
            try {
                while (isRecording) {
                    int read = audioRecord.read(buffer, 0, buffer.length);
                    if (read > 0) {
                        outputStream.write(buffer, 0, read);
                        totalRead += read;
                    }
                }
            } catch (IOException e) {
                e.printStackTrace();
            }

            // 录制完成后，更新 WAV 文件头
            try {
                updateWavHeader(outputPath, totalRead);
                sendFileUpdateBroadcast(outputPath); // 传入文件路径
            } catch (IOException e) {
                Log.e(TAG, "Error updating WAV header", e);
            }
        }
    }

    // 更新 WAV 文件头
    private void updateWavHeader(String filePath, long totalAudioLen) throws IOException {
        RandomAccessFile file = new RandomAccessFile(filePath, "rw");

        // 更新文件大小
        long totalDataLen = totalAudioLen + 36;
        file.seek(4);
        file.write((byte) (totalDataLen & 0xff));
        file.write((byte) ((totalDataLen >> 8) & 0xff));
        file.write((byte) ((totalDataLen >> 16) & 0xff));
        file.write((byte) ((totalDataLen >> 24) & 0xff));

        // 更新数据块大小
        file.seek(40);
        file.write((byte) (totalAudioLen & 0xff));
        file.write((byte) ((totalAudioLen >> 8) & 0xff));
        file.write((byte) ((totalAudioLen >> 16) & 0xff));
        file.write((byte) ((totalAudioLen >> 24) & 0xff));

        file.close();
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
        File recordDir = new File(getExternalFilesDir(null), "Record");
        Log.d(TAG, "Directory: " + (recordDir != null ? recordDir.getAbsolutePath() : "null"));

        if (recordDir != null && recordDir.exists()) {
            File[] files = recordDir.listFiles();
            Log.d(TAG, "Total files: " + (files != null ? files.length : 0));

            if (files != null) {
                for (File file : files) {
                    Log.d(TAG, "File: " + file.getName() + ", isFile: " + file.isFile());
                    if (file.isFile() && (file.getName().endsWith(".wav") ||
                        file.getName().endsWith(".mp3"))) {
                        recordedFiles.add(file.getAbsolutePath());
                        Log.d(TAG, "Added file: " + file.getAbsolutePath());
                    }
                }
            }
        }
        Log.d(TAG, "Recorded files count: " + recordedFiles.size());
        return recordedFiles;
    }

    // 在录制完成后发送广播
    private void sendFileUpdateBroadcast(String filePath) {
        Intent intent = new Intent("com.zerok.ra.RECORDED_FILES_UPDATED");
        intent.putExtra("file_path", filePath);
        sendBroadcast(intent);
    }


    // WAV 文件头部信息
    private void writeWavHeader(FileOutputStream out, long totalAudioLen,
                               long sampleRate, int channels, int bitsPerSample) throws IOException {
        long byteRate = sampleRate * channels * bitsPerSample / 8;

        byte[] header = new byte[44];
        // "RIFF"
        header[0] = 'R'; header[1] = 'I'; header[2] = 'F'; header[3] = 'F';
        // 文件大小
        long totalDataLen = totalAudioLen + 36;
        header[4] = (byte) (totalDataLen & 0xff);
        header[5] = (byte) ((totalDataLen >> 8) & 0xff);
        header[6] = (byte) ((totalDataLen >> 16) & 0xff);
        header[7] = (byte) ((totalDataLen >> 24) & 0xff);
        // "WAVE"
        header[8] = 'W'; header[9] = 'A'; header[10] = 'V'; header[11] = 'E';
        // "fmt " chunk
        header[12] = 'f'; header[13] = 'm'; header[14] = 't'; header[15] = ' ';
        // fmt chunk size
        header[16] = 16; // 16 for PCM
        header[17] = 0; header[18] = 0; header[19] = 0;
        // audio format (1 for PCM)
        header[20] = 1; header[21] = 0;
        // channels
        header[22] = (byte) channels; header[23] = 0;
        // sample rate
        header[24] = (byte) (sampleRate & 0xff);
        header[25] = (byte) ((sampleRate >> 8) & 0xff);
        header[26] = (byte) ((sampleRate >> 16) & 0xff);
        header[27] = (byte) ((sampleRate >> 24) & 0xff);
        // byte rate
        header[28] = (byte) (byteRate & 0xff);
        header[29] = (byte) ((byteRate >> 8) & 0xff);
        header[30] = (byte) ((byteRate >> 16) & 0xff);
        header[31] = (byte) ((byteRate >> 24) & 0xff);
        // block align
        header[32] = (byte) (channels * bitsPerSample / 8);
        header[33] = 0;
        // bits per sample
        header[34] = (byte) bitsPerSample; header[35] = 0;
        // "data" chunk
        header[36] = 'd'; header[37] = 'a'; header[38] = 't'; header[39] = 'a';
        // data chunk size
        header[40] = (byte) (totalAudioLen & 0xff);
        header[41] = (byte) ((totalAudioLen >> 8) & 0xff);
        header[42] = (byte) ((totalAudioLen >> 16) & 0xff);
        header[43] = (byte) ((totalAudioLen >> 24) & 0xff);

        out.write(header, 0, 44);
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