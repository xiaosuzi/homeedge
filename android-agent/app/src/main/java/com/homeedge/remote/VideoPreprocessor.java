package com.homeedge.remote;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.util.Log;

import java.nio.ByteBuffer;

public class VideoPreprocessor {
    private static final String TAG = "VideoPreprocessor";

    private int cropLeft = 0;
    private int cropTop = 0;
    private int cropRight = 0;
    private int cropBottom = 0;

    private int rotationDegrees = 0;
    private float scaleX = 1.0f;
    private float scaleY = 1.0f;

    private boolean verticalFlip = false;
    private boolean horizontalFlip = false;

    private int targetWidth = 0;
    private int targetHeight = 0;

    private final Paint paint;
    private final Matrix matrix;
    private Bitmap workingBitmap;
    private Canvas workingCanvas;

    public VideoPreprocessor() {
        paint = new Paint();
        paint.setFilterBitmap(true);
        paint.setAntiAlias(true);
        matrix = new Matrix();
    }

    public void setCrop(int left, int top, int right, int bottom) {
        this.cropLeft = left;
        this.cropTop = top;
        this.cropRight = right;
        this.cropBottom = bottom;
        Log.i(TAG, String.format("Crop set: left=%d, top=%d, right=%d, bottom=%d",
                left, top, right, bottom));
    }

    public void setRotation(int degrees) {
        this.rotationDegrees = degrees % 360;
        Log.i(TAG, "Rotation set: " + rotationDegrees + " degrees");
    }

    public void setScale(float scaleX, float scaleY) {
        this.scaleX = scaleX;
        this.scaleY = scaleY;
        Log.i(TAG, String.format("Scale set: %.2f x %.2f", scaleX, scaleY));
    }

    public void setVerticalFlip(boolean flip) {
        this.verticalFlip = flip;
    }

    public void setHorizontalFlip(boolean flip) {
        this.horizontalFlip = flip;
    }

    public void setTargetResolution(int width, int height) {
        this.targetWidth = width;
        this.targetHeight = height;
        Log.i(TAG, String.format("Target resolution: %dx%d", width, height));
    }

    public int[] preprocessFrame(byte[] yuvData, int width, int height) {
        if (yuvData == null || yuvData.length == 0) {
            return null;
        }

        try {
            Bitmap bitmap = yuvToBitmap(yuvData, width, height);
            if (bitmap == null) {
                return null;
            }

            Bitmap processed = preprocessBitmap(bitmap, width, height);

            if (processed != bitmap) {
                bitmap.recycle();
            }

            if (processed == null) {
                return null;
            }

            byte[] yuv = bitmapToYuv(processed, processed.getWidth(), processed.getHeight());
            processed.recycle();

            return new int[]{processed.getWidth(), processed.getHeight()};

        } catch (Exception e) {
            Log.e(TAG, "Error preprocessing frame", e);
            return null;
        }
    }

    public Bitmap preprocessBitmap(Bitmap input, int width, int height) {
        if (input == null) {
            return null;
        }

        try {
            matrix.reset();

            int currentWidth = width;
            int currentHeight = height;

            if (cropLeft > 0 || cropTop > 0 || cropRight > 0 || cropBottom > 0) {
                int cropWidth = currentWidth - cropLeft - cropRight;
                int cropHeight = currentHeight - cropTop - cropBottom;

                if (cropWidth > 0 && cropHeight > 0) {
                    matrix.postTranslate(-cropLeft, -cropTop);
                    currentWidth = cropWidth;
                    currentHeight = cropHeight;
                }
            }

            if (rotationDegrees != 0) {
                matrix.postRotate(rotationDegrees, currentWidth / 2f, currentHeight / 2f);
                if (rotationDegrees == 90 || rotationDegrees == 270) {
                    int temp = currentWidth;
                    currentWidth = currentHeight;
                    currentHeight = temp;
                }
            }

            if (horizontalFlip) {
                matrix.postScale(-1, 1, currentWidth / 2f, currentHeight / 2f);
            }

            if (verticalFlip) {
                matrix.postScale(1, -1, currentWidth / 2f, currentHeight / 2f);
            }

            if (scaleX != 1.0f || scaleY != 1.0f) {
                matrix.postScale(scaleX, scaleY);
                currentWidth = (int) (currentWidth * scaleX);
                currentHeight = (int) (currentHeight * scaleY);
            }

            if (targetWidth > 0 && targetHeight > 0) {
                float scaleFactorX = (float) targetWidth / currentWidth;
                float scaleFactorY = (float) targetHeight / currentHeight;
                matrix.postScale(scaleFactorX, scaleFactorY);
                currentWidth = targetWidth;
                currentHeight = targetHeight;
            }

            Bitmap.Config config = input.getConfig();
            if (config == null) {
                config = Bitmap.Config.ARGB_8888;
            }

            Bitmap result = Bitmap.createBitmap(currentWidth, currentHeight, config);

            workingCanvas = new Canvas(result);
            workingCanvas.drawBitmap(input, matrix, paint);

            return result;

        } catch (Exception e) {
            Log.e(TAG, "Error in preprocessBitmap", e);
            return input;
        }
    }

    private Bitmap yuvToBitmap(byte[] yuv, int width, int height) {
        try {
            int ySize = width * height;
            int uSize = (width / 2) * (height / 2);

            if (yuv.length < ySize + uSize * 2) {
                return null;
            }

            byte[] y = new byte[ySize];
            byte[] u = new byte[uSize];
            byte[] v = new byte[uSize];

            System.arraycopy(yuv, 0, y, 0, ySize);
            System.arraycopy(yuv, ySize, u, 0, uSize);
            System.arraycopy(yuv, ySize + uSize, v, 0, uSize);

            int[] argb = new int[width * height];

            for (int i = 0; i < height; i++) {
                for (int j = 0; j < width; j++) {
                    int yIndex = i * width + j;
                    int uvIndex = (i / 2) * (width / 2) + (j / 2);

                    int yValue = y[yIndex] & 0xFF;
                    int uValue = u[uvIndex] & 0xFF;
                    int vValue = v[uvIndex] & 0xFF;

                    int r = (int) (yValue + 1.402 * (vValue - 128));
                    int g = (int) (yValue - 0.344136 * (uValue - 128) - 0.714136 * (vValue - 128));
                    int b = (int) (yValue + 1.772 * (uValue - 128));

                    r = Math.max(0, Math.min(255, r));
                    g = Math.max(0, Math.min(255, g));
                    b = Math.max(0, Math.min(255, b));

                    argb[yIndex] = Color.argb(255, r, g, b);
                }
            }

            Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            bitmap.setPixels(argb, 0, width, 0, 0, width, height);

            return bitmap;

        } catch (Exception e) {
            Log.e(TAG, "Error converting YUV to bitmap", e);
            return null;
        }
    }

    private byte[] bitmapToYuv(Bitmap bitmap, int width, int height) {
        try {
            int[] pixels = new int[width * height];
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height);

            byte[] yuv = new byte[width * height * 3 / 2];
            int yIndex = 0;
            int uvIndex = width * height;

            for (int j = 0; j < height; j++) {
                for (int i = 0; i < width; i++) {
                    int pixel = pixels[j * width + i];

                    int r = (pixel >> 16) & 0xFF;
                    int g = (pixel >> 8) & 0xFF;
                    int b = pixel & 0xFF;

                    int y = (int) (0.299 * r + 0.587 * g + 0.114 * b);
                    y = Math.max(0, Math.min(255, y));

                    yuv[yIndex++] = (byte) y;

                    if (j % 2 == 0 && i % 2 == 0) {
                        int u = (int) (-0.169 * r - 0.331 * g + 0.500 * b + 128);
                        int v = (int) (0.500 * r - 0.419 * g - 0.081 * b + 128);

                        u = Math.max(0, Math.min(255, u));
                        v = Math.max(0, Math.min(255, v));

                        yuv[uvIndex++] = (byte) u;
                        yuv[uvIndex++] = (byte) v;
                    }
                }
            }

            return yuv;

        } catch (Exception e) {
            Log.e(TAG, "Error converting bitmap to YUV", e);
            return null;
        }
    }

    public void reset() {
        cropLeft = 0;
        cropTop = 0;
        cropRight = 0;
        cropBottom = 0;
        rotationDegrees = 0;
        scaleX = 1.0f;
        scaleY = 1.0f;
        verticalFlip = false;
        horizontalFlip = false;
        targetWidth = 0;
        targetHeight = 0;

        if (workingBitmap != null && !workingBitmap.isRecycled()) {
            workingBitmap.recycle();
            workingBitmap = null;
        }

        Log.i(TAG, "VideoPreprocessor reset");
    }

    public void release() {
        reset();
        Log.i(TAG, "VideoPreprocessor released");
    }
}