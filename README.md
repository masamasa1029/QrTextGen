# QRコード生成 (QrTextGen) v1.2.1

テキストから QR コードを生成するだけの、最小の Android アプリ。
広告なし、ネットワーク通信なし、権限なし。

- パッケージ名: `jp.masamasa1029.qrtextgen`
- 言語: Java のみ (Kotlin 不使用)
- minSdk 28 (Android 9)、targetSdk / compileSdk 35 (Android 15)
- 依存: ZXing core 3.5.3 のみ (AppCompat 不使用)

## 使い方

1. アプリを開いてテキストを入力すると、その場で QR コードが表示されます
   (生成ボタンはありません。入力のたびに自動で作り直します)。
2. 「貼り付け」ボタンでクリップボードのテキストを入れられます。
   「クリア」で入力を消します。
3. 他のアプリの「共有」からこのアプリを選ぶと、共有されたテキストの
   QR コードがそのまま表示されます。
4. 「画像を保存」で QR コードを PNG 画像として保存できます
   (Android 10 以降は Pictures/QrTextGen フォルダへ、Android 9 では
   保存先の選択画面が出ます。どちらも権限は不要です)。
5. 「画像を共有」で QR コードの PNG 画像を他のアプリへ送れます。
6. クイック設定パネルの編集画面から「QR生成」タイルを追加すると、
   タイルのタップで直接起動できます。

文字コードは UTF-8、誤り訂正レベルは M (約 15% まで復元可能) です。
入れられるのは UTF-8 で約 2,300 バイトまでで、超えるとエラー表示に
なります。Android 10 以降ではダークモードに追従します
(QR コード部分は読み取りのため常に白背景です)。

## インストール手順

APK は [Releases](https://github.com/masamasa1029/QrTextGen/releases) から
ダウンロードできます。固定の署名鍵で署名されているため、更新インストール
できます。Play ストア経由ではないので、サイドロードで入れます。

1. Releases から `QrTextGen_v1.2.1.apk` をダウンロードして端末にコピーする。
2. 端末で APK を開いてインストールする。
   初回は「不明なアプリのインストール」を許可する必要がある。

## 注意事項

- Releases の APK は作者の固定鍵で署名されています。Play ストア経由の
  配布ではないため、インストール時に警告が出る場合があります。
  自分でビルドして配布する場合は、自分の署名鍵を使ってください
  (署名が違う APK は更新インストールできません)。
- 入力したテキストは保存されません (画面回転時の復元だけ)。
  履歴機能はありません。

## ビルド方法

### GitHub Actions (手動実行)

GitHub のリポジトリページで Actions タブ →「Build APK」→
「Run workflow」から、任意のタイミングでビルドできます
(push では自動実行しません)。成果物は GitHub Releases の
`v<バージョン>` に APK が直接添付されます (Actions の Artifacts は
仕様上かならず zip になるため使っていません)。同じバージョンで
再実行した場合は、既存リリースの APK が上書きされます。

### ローカル

通常の環境では Gradle でビルドできます。

```sh
cd QrTextGen
./gradlew assembleDebug
# 成果物: app/build/outputs/apk/debug/app-debug.apk
```

Java の HTTP クライアントがプロキシ経由で依存を取得できない環境では、
Android SDK のツールだけで作る代替スクリプトが
あります。ZXing core の jar を curl で取得し、SHA-1 を照合してから
aapt2 / javac / d8 / zipalign / apksigner で組み立てます。

```sh
cd QrTextGen
./build-manual.sh
# 成果物: QrTextGen_v<バージョン>.apk (固定鍵があればそれで、無ければ debug 鍵で署名)
```

ビルド環境: OpenJDK 17、Gradle 8.11、
Android Gradle Plugin 8.7.2、Android SDK (platforms;android-35、
build-tools;35.0.0)。

## 検証について

- 代替スクリプトでのビルド + `apksigner verify` (v3 署名 OK) +
  `aapt2 dump badging` / `dump permissions` (権限なし) /
  `dump xmltree` (共有受け取りの intent-filter) まで確認済み。
- QR 生成ロジックは JVM 上で往復テスト済み: URL、日本語、改行入り、
  絵文字、2,000 文字のテキストを生成して読み戻し、一致を確認。
  2,400 文字は容量超過で正しくエラーになることも確認。
- 実機確認済み (2026-12-15): 生成・保存・共有・上部余白が問題ないことを実機で確認。
- クイック設定タイルも実機確認済み (2026-12-15): タイルへの追加と
  タップでの起動を実機で確認。

## ソース構成

| ファイル | 役割 |
| --- | --- |
| `app/src/main/AndroidManifest.xml` | 唯一の Activity の宣言 (ランチャー + 共有受け取り)。権限は宣言しない |
| `app/src/main/java/jp/masamasa1029/qrtextgen/MainActivity.java` | 入力監視、QR 生成 (ZXing)、貼り付け/クリア、共有テキストの受け取り、画像の保存・共有 |
| `app/src/main/java/jp/masamasa1029/qrtextgen/QrImageProvider.java` | QR 画像共有専用の ContentProvider (FileProvider の代わり) |
| `app/src/main/res/layout/activity_main.xml` | 入力欄・ボタン・状態表示・QR 画像のレイアウト |
| `app/src/main/res/drawable/ic_launcher_*.xml` | QR コード模様のベクターアイコン (PNG 不使用) |
| `build-manual.sh` | Gradle を使わない代替ビルドスクリプト |
| `.github/workflows/build.yml` | GitHub Actions の手動ビルド (workflow_dispatch) |

## ライセンス

このアプリは MIT License です。詳細は [LICENSE](LICENSE) を参照してください。
ZXing は Apache License 2.0 です。
https://github.com/zxing/zxing
