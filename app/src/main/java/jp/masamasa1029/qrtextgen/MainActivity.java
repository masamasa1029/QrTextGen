package jp.masamasa1029.qrtextgen;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;

import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.Map;

/**
 * アプリの唯一の画面。テキストを入力すると QR コードを表示するだけ。
 *
 * <p>用語ガイド:</p>
 * <ul>
 *   <li>ZXing: QR コード生成に使うライブラリ。ここでは生成側だけを使う。</li>
 *   <li>BitMatrix: QR コードの白黒のマス目を表す二次元の表。
 *       true のマスが黒、false のマスが白。</li>
 *   <li>誤り訂正レベル (ErrorCorrectionLevel): QR コードの一部が汚れたり
 *       隠れたりしても読み取れるようにする冗長さ。M は約 15% まで復元
 *       できる標準的な設定で、入れられる文字数とのバランスが良い。</li>
 *   <li>クワイエットゾーン: QR コードの周りの白い余白。読み取りに必要。</li>
 *   <li>ACTION_SEND: 他のアプリの「共有」からテキストを受け取る仕組み。</li>
 * </ul>
 *
 * <p>動作:</p>
 * <ol>
 *   <li>テキストを入力するたびに QR コードを自動で生成し直す
 *       (生成ボタンは置かない)。</li>
 *   <li>他のアプリから共有されたテキストがあれば、それを初期値にする。</li>
 *   <li>テキストが長すぎて QR コードに入らない場合は、画像を消して
 *       その旨を表示する。</li>
 * </ol>
 */
public class MainActivity extends Activity {

    /** 生成する QR コード画像の一辺のピクセル数。表示時に縮小される。 */
    private static final int QR_IMAGE_SIZE_PIXELS = 1024;

    private EditText inputTextEdit;
    private TextView statusTextView;
    private ImageView qrImageView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        inputTextEdit = findViewById(R.id.input_text);
        statusTextView = findViewById(R.id.status_text);
        qrImageView = findViewById(R.id.qr_image);

        // 入力が変わるたびに QR コードを作り直す。
        // 画面回転時の入力復元でもこの通知が来るので、回転後も表示が戻る。
        inputTextEdit.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence text, int start, int count, int after) {
                // 何もしない (変更後の afterTextChanged だけ使う)。
            }

            @Override
            public void onTextChanged(CharSequence text, int start, int before, int count) {
                // 何もしない (変更後の afterTextChanged だけ使う)。
            }

            @Override
            public void afterTextChanged(Editable editableText) {
                updateQrCode(editableText.toString());
            }
        });

        Button pasteButton = findViewById(R.id.button_paste);
        pasteButton.setOnClickListener(view -> pasteFromClipboard());

        Button clearButton = findViewById(R.id.button_clear);
        clearButton.setOnClickListener(view -> inputTextEdit.setText(""));

        // 共有から起動された場合は、そのテキストを初期値にする。
        // (画面回転などの再生成時は入力欄の復元に任せ、上書きしない)
        if (savedInstanceState == null) {
            applySharedText(getIntent());
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        // 既に開いている状態で共有されたら、入力を共有テキストに差し替える。
        applySharedText(intent);
    }

    /**
     * 共有 (ACTION_SEND) で渡されたテキストがあれば入力欄に入れる。
     * 入れると TextWatcher 経由で QR コードも自動で表示される。
     */
    private void applySharedText(Intent intent) {
        if (intent == null || !Intent.ACTION_SEND.equals(intent.getAction())) {
            return;
        }
        CharSequence sharedText = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
        if (sharedText == null || sharedText.length() == 0) {
            // 本文が無い共有では件名 (EXTRA_SUBJECT) を代わりに使う。
            sharedText = intent.getCharSequenceExtra(Intent.EXTRA_SUBJECT);
        }
        if (sharedText != null && sharedText.length() > 0) {
            inputTextEdit.setText(sharedText);
            // カーソルを末尾に置いて、続きを編集しやすくする。
            inputTextEdit.setSelection(sharedText.length());
        }
    }

    /** クリップボードのテキストを入力欄に入れる。空ならその旨を知らせる。 */
    private void pasteFromClipboard() {
        ClipboardManager clipboardManager =
                (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        ClipData clipData = (clipboardManager == null) ? null : clipboardManager.getPrimaryClip();
        if (clipData == null || clipData.getItemCount() == 0) {
            Toast.makeText(this, "クリップボードが空です", Toast.LENGTH_SHORT).show();
            return;
        }
        CharSequence clipboardText = clipData.getItemAt(0).coerceToText(this);
        if (clipboardText == null || clipboardText.length() == 0) {
            Toast.makeText(this, "クリップボードにテキストがありません", Toast.LENGTH_SHORT).show();
            return;
        }
        inputTextEdit.setText(clipboardText);
        inputTextEdit.setSelection(clipboardText.length());
    }

    /**
     * テキストから QR コードを作って表示する。
     * 空なら画像を消し、長すぎて入らない場合はエラーを表示する。
     */
    private void updateQrCode(String text) {
        if (text.isEmpty()) {
            qrImageView.setImageBitmap(null);
            statusTextView.setText(R.string.status_empty);
            return;
        }

        int utf8ByteCount = text.getBytes(StandardCharsets.UTF_8).length;
        try {
            Bitmap qrBitmap = createQrBitmap(text);
            qrImageView.setImageBitmap(qrBitmap);
            statusTextView.setText(text.length() + " 文字 / " + utf8ByteCount + " バイト (UTF-8)");
        } catch (WriterException | IllegalArgumentException exception) {
            // QR コードの最大容量 (誤り訂正 M・UTF-8 で約 2,300 バイト) を
            // 超えるとここに来る。
            qrImageView.setImageBitmap(null);
            statusTextView.setText("テキストが長すぎてQRコードにできません ("
                    + text.length() + " 文字 / " + utf8ByteCount + " バイト)");
        }
    }

    /**
     * ZXing でテキストを QR コードのマス目 (BitMatrix) に変換し、
     * 黒白の Bitmap に描く。
     */
    private Bitmap createQrBitmap(String text) throws WriterException {
        Map<EncodeHintType, Object> encodeHints = new EnumMap<>(EncodeHintType.class);
        // 日本語などを正しく入れるため、文字コードは UTF-8 を明示する。
        encodeHints.put(EncodeHintType.CHARACTER_SET, StandardCharsets.UTF_8.name());
        encodeHints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M);
        // 周りの白い余白 (クワイエットゾーン) は 2 マス分。
        // 画像の外側にもレイアウト側で白い padding がある。
        encodeHints.put(EncodeHintType.MARGIN, 2);

        BitMatrix bitMatrix = new QRCodeWriter().encode(
                text, BarcodeFormat.QR_CODE,
                QR_IMAGE_SIZE_PIXELS, QR_IMAGE_SIZE_PIXELS, encodeHints);

        int width = bitMatrix.getWidth();
        int height = bitMatrix.getHeight();
        int[] pixels = new int[width * height];
        for (int y = 0; y < height; y++) {
            int rowOffset = y * width;
            for (int x = 0; x < width; x++) {
                pixels[rowOffset + x] = bitMatrix.get(x, y) ? Color.BLACK : Color.WHITE;
            }
        }
        return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888);
    }
}
