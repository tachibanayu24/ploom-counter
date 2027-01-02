# ploom-counter

Ploom AURA の使用本数を Bluetooth で自動記録する Android アプリ。通信形式と実機で確かめた挙動は `docs/bluetooth.md` に書く。

## ビルドとテスト

- JDK は Android Studio 同梱のものを使う（`JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"`）
- 変更したら `./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug` を通す
- 端末テストに `connectedAndroidTest` を使わない（終了時にアプリをアンインストールし、端末の記録が消える）
    - `./gradlew :app:assembleDebug :app:assembleDebugAndroidTest` でビルドする
    - 両方の APK を `adb install -r` で入れ、`adb shell am instrument -w dev.tachibanayu24.ploom.test/androidx.test.runner.AndroidJUnitRunner` で実行する
    - 終わったら `adb uninstall dev.tachibanayu24.ploom.test` でテスト用の APK だけを消す
- 折りたたみ端末の画面は `adb exec-out screencap -d <display-id> -p` で撮る（ID は `dumpsys SurfaceFlinger --display-id`）

## 本体との通信

- 本体へ送ってよい要求は `E3`（状態）、`C1`（最古の履歴）、`C4`（履歴の消去）だけ
- `C4` は未消去の吸引履歴を全件消去し、元に戻せない。保存したか、理由を付けて不採用にした記録を読んだ直後にだけ送る
- 実機で新しい挙動が分かったら、`docs/bluetooth.md` に確かめた範囲（ファームウェア、台数）と一緒に書く

## 不具合の調査

- アプリは動作ログを端末内に 7 日分残す（`Journal.kt`）。まずこれを読む
    - デバッグビルドでは `adb shell "run-as dev.tachibanayu24.ploom cat files/journal/<日付>.log"`
    - それ以外は、設定の「動作ログを書き出し」で保存したファイルをもらう
- 判断や通信の分岐を足すときは、後から経過を追えるようにログにも書く
- 公開リポジトリなので、実際の利用記録が写った画面写真やログを PR や Issue に貼らない

## 進め方

- PR は CI が通ればマージしてよい
