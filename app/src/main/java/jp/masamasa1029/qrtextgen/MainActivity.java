package jp.masamasa1029.qrtextgen;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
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

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.EnumMap;
import java.util.Locale;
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
 *   <li>ACTION_SEND: 他のアプリの「共有」からテキストを受け取る仕組み。
 *       画像の共有では逆に、このアプリから他のアプリへ送る。</li>
 *   <li>MediaStore: 端末の写真・画像置き場 (ギャラリー) への登録口。
 *       Android 10 以降は権限なしで Pictures フォルダへ保存できる。</li>
 *   <li>SAF (Storage Access Framework): 保存先をユーザーが選ぶ仕組み。
 *       Android 9 では MediaStore 保存に権限が要るため、代わりに使う。</li>
 *   <li>ContentProvider: アプリ内のファイルを content:// URI で
 *       他のアプリへ渡す仕組み。画像共有で使う (QrImageProvider)。</li>
 * </ul>
 *
 * <p>動作:</p>
 * <ol>
 *   <li>テキストを入力するたびに QR コードを自動で生成し直す
 *       (生成ボタンは置かない)。</li>
 *   <li>他のアプリから共有されたテキストがあれば、それを初期値にする。</li>
 *   <li>テキストが長すぎて QR コードに入らない場合は、画像を消して
 *       その旨を表示する。</li>
 *   <li>表示中の QR コードは PNG 画像として保存・共有できる。</li>
 * </ol>
 */
public class MainActivity extends Activity {

    /** 生成する QR コード画像の一辺のピクセル数。表示時に縮小される。 */
    private static final int QR_IMAGE_SIZE_PIXELS = 1024;

    /** Android 9 用の保存先選択 (SAF) のリクエストコード。 */
    private static final int REQUEST_CREATE_DOCUMENT = 1;

    private EditText inputTextEdit;
    private TextView statusTextView;
    private ImageView qrImageView;
    private Button saveImageButton;
    private Button shareImageButton;

    /** 現在表示中の QR コード画像。表示していないときは null。 */
    private Bitmap currentQrBitmap;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        // targetSdk 35 ではステータスバー裏まで画面が描画される
        // (エッジトゥエッジ) ため、そのままだと入力欄が画面上部に
        // 張り付いてしまう。バーの高さ分だけ上下の余白を足す。
        View contentLayout = findViewById(R.id.content_layout);
        contentLayout.setOnApplyWindowInsetsListener((view, windowInsets) -> {
            int basePaddingPixels =
                    Math.round(16 * getResources().getDisplayMetrics().density);
            view.setPadding(
                    basePaddingPixels,
                    basePaddingPixels + windowInsets.getSystemWindowInsetTop(),
                    basePaddingPixels,
                    basePaddingPixels + windowInsets.getSystemWindowInsetBottom());
            return windowInsets;
        });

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

        saveImageButton = findViewById(R.id.button_save_image);
        saveImageButton.setOnClickListener(view -> saveQrImage());
        shareImageButton = findViewById(R.id.button_share_image);
        shareImageButton.setOnClickListener(view -> shareQrImage());
        // QR コードが表示されるまでは保存・共有できない。
        saveImageButton.setEnabled(false);
        shareImageButton.setEnabled(false);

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
            showQrBitmap(null);
            statusTextView.setText(R.string.status_empty);
            return;
        }

        int utf8ByteCount = text.getBytes(StandardCharsets.UTF_8).length;
        try {
            showQrBitmap(createQrBitmap(text));
            statusTextView.setText(text.length() + " 文字 / " + utf8ByteCount + " バイト (UTF-8)");
        } catch (WriterException | IllegalArgumentException exception) {
            // QR コードの最大容量 (誤り訂正 M・UTF-8 で約 2,300 バイト) を
            // 超えるとここに来る。
            showQrBitmap(null);
            statusTextView.setText("テキストが長すぎてQRコードにできません ("
                    + text.length() + " 文字 / " + utf8ByteCount + " バイト)");
        }
    }

    /**
     * QR コード画像を表示し、保存・共有ボタンの有効/無効を合わせる。
     * null を渡すと画像を消してボタンも無効にする。
     */
    private void showQrBitmap(Bitmap qrBitmap) {
        currentQrBitmap = qrBitmap;
        qrImageView.setImageBitmap(qrBitmap);
        boolean hasQrImage = (qrBitmap != null);
        saveImageButton.setEnabled(hasQrImage);
        shareImageButton.setEnabled(hasQrImage);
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

    /** 保存ファイル名を作る。例: qr_20261215_000700.png */
    private String createQrImageFileName() {
        String timestamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
        return "qr_" + timestamp + ".png";
    }

    /** 表示中の QR コードを PNG として出力ストリームへ書く。 */
    private void writeCurrentQrPng(OutputStream outputStream) throws IOException {
        if (!currentQrBitmap.compress(Bitmap.CompressFormat.PNG, 100, outputStream)) {
            throw new IOException("PNG への変換に失敗しました");
        }
    }

    /**
     * 表示中の QR コードを PNG 画像として保存する。
     * Android 10 以降は Pictures/QrTextGen へ直接保存し、
     * Android 9 では保存先をユーザーに選んでもらう (どちらも権限不要)。
     */
    private void saveQrImage() {
        if (currentQrBitmap == null) {
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            saveQrImageToMediaStore();
        } else {
            Intent createDocumentIntent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            createDocumentIntent.addCategory(Intent.CATEGORY_OPENABLE);
            createDocumentIntent.setType("image/png");
            createDocumentIntent.putExtra(Intent.EXTRA_TITLE, createQrImageFileName());
            startActivityForResult(createDocumentIntent, REQUEST_CREATE_DOCUMENT);
        }
    }

    /** Android 10 以降の保存処理。MediaStore 経由でギャラリーに登録する。 */
    private void saveQrImageToMediaStore() {
        ContentValues imageValues = new ContentValues();
        imageValues.put(MediaStore.Images.Media.DISPLAY_NAME, createQrImageFileName());
        imageValues.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
        imageValues.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/QrTextGen");
        // 書き込み終わるまで他のアプリから見えないようにする印。
        imageValues.put(MediaStore.Images.Media.IS_PENDING, 1);

        Uri imageUri = getContentResolver().insert(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI, imageValues);
        if (imageUri == null) {
            Toast.makeText(this, "保存に失敗しました", Toast.LENGTH_SHORT).show();
            return;
        }
        try (OutputStream outputStream = getContentResolver().openOutputStream(imageUri)) {
            if (outputStream == null) {
                throw new IOException("保存先を開けませんでした");
            }
            writeCurrentQrPng(outputStream);
        } catch (IOException exception) {
            // 中途半端な登録を残さないよう消してから知らせる。
            getContentResolver().delete(imageUri, null, null);
            Toast.makeText(this, "保存に失敗しました", Toast.LENGTH_SHORT).show();
            return;
        }
        imageValues.clear();
        imageValues.put(MediaStore.Images.Media.IS_PENDING, 0);
        getContentResolver().update(imageUri, imageValues, null, null);
        Toast.makeText(this, "Pictures/QrTextGen に保存しました", Toast.LENGTH_SHORT).show();
    }

    /** Android 9 用の保存先選択の結果を受け取り、選ばれた場所へ書く。 */
    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent resultIntent) {
        super.onActivityResult(requestCode, resultCode, resultIntent);
        if (requestCode != REQUEST_CREATE_DOCUMENT
                || resultCode != RESULT_OK
                || resultIntent == null
                || resultIntent.getData() == null
                || currentQrBitmap == null) {
            return;
        }
        try (OutputStream outputStream =
                     getContentResolver().openOutputStream(resultIntent.getData())) {
            if (outputStream == null) {
                throw new IOException("保存先を開けませんでした");
            }
            writeCurrentQrPng(outputStream);
            Toast.makeText(this, "保存しました", Toast.LENGTH_SHORT).show();
        } catch (IOException exception) {
            Toast.makeText(this, "保存に失敗しました", Toast.LENGTH_SHORT).show();
        }
    }

    /**
     * 表示中の QR コードを PNG 画像として他のアプリへ共有する。
     * 画像はキャッシュフォルダの固定ファイルに書き、QrImageProvider の
     * content:// URI で渡す (相手には読み取り権限だけを付ける)。
     */
    private void shareQrImage() {
        if (currentQrBitmap == null) {
            return;
        }
        File shareImageFile = QrImageProvider.getShareImageFile(this);
        try (OutputStream outputStream = new FileOutputStream(shareImageFile)) {
            writeCurrentQrPng(outputStream);
        } catch (IOException exception) {
            Toast.makeText(this, "共有用画像の作成に失敗しました", Toast.LENGTH_SHORT).show();
            return;
        }

        Intent shareIntent = new Intent(Intent.ACTION_SEND);
        shareIntent.setType("image/png");
        shareIntent.putExtra(Intent.EXTRA_STREAM, QrImageProvider.getShareImageUri());
        shareIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(shareIntent, "QRコード画像を共有"));
    }
}
