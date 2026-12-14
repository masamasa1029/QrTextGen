package jp.masamasa1029.qrtextgen;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * QR コード画像の共有専用の ContentProvider。
 *
 * <p>用語ガイド:</p>
 * <ul>
 *   <li>ContentProvider: アプリ内のデータを content:// URI で他のアプリへ
 *       渡す仕組み。ここでは共有用 PNG ファイル1つだけを渡す。</li>
 *   <li>authority: URI の発行元を表す一意な名前。マニフェストの
 *       android:authorities と一致させる。</li>
 *   <li>ParcelFileDescriptor: ファイルを開いた状態を他のプロセスへ
 *       渡すための入れ物。</li>
 * </ul>
 *
 * <p>AndroidX の FileProvider を使えば同じことができるが、依存を
 * 増やさないため最小限の自前実装にしている。渡すファイルは
 * キャッシュフォルダ内の固定名ファイルだけで、URI のパスに
 * 何が書かれていてもそれ以外は開かない。</p>
 */
public class QrImageProvider extends ContentProvider {

    /** マニフェストの android:authorities と同じ値。 */
    private static final String AUTHORITY = "jp.masamasa1029.qrtextgen.qrimageprovider";

    /** 共有用 PNG のファイル名 (キャッシュフォルダ内)。 */
    private static final String SHARE_IMAGE_FILE_NAME = "qr_share.png";

    /** 共有用 PNG ファイルの場所を返す。MainActivity がここへ書く。 */
    public static File getShareImageFile(Context context) {
        return new File(context.getCacheDir(), SHARE_IMAGE_FILE_NAME);
    }

    /** 共有相手へ渡す content:// URI を返す。 */
    public static Uri getShareImageUri() {
        return Uri.parse("content://" + AUTHORITY + "/" + SHARE_IMAGE_FILE_NAME);
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    /**
     * 共有相手が画像を読むときに呼ばれる。
     * 読み取り専用で、固定ファイルだけを開く。
     */
    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (mode == null || !mode.startsWith("r")) {
            throw new FileNotFoundException("読み取り専用です: " + mode);
        }
        File shareImageFile = getShareImageFile(getContext());
        if (!shareImageFile.isFile()) {
            throw new FileNotFoundException("共有用画像がありません");
        }
        return ParcelFileDescriptor.open(shareImageFile, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public String getType(Uri uri) {
        return "image/png";
    }

    // 以下は画像ファイルの受け渡しには不要な操作なので、何もしない。

    @Override
    public Cursor query(Uri uri, String[] projection, String selection,
                        String[] selectionArgs, String sortOrder) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }
}
