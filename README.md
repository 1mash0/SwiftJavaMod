# SwiftJavaMod 開発メモ

Forge MOD から [`swift-java`](https://github.com/swiftlang/swift-java) を使って Swift コードを呼び出すための構成メモ。

## 確認済みの結果

`runClient` 上で、Forge MOD の Java コードから Swift コードを呼び出せることを確認済み。

成功ログ例:

```text
[Worker-Main-10/INFO] [co.ex.sw.SwiftJavaMod/]: HELLO FROM COMMON SETUP
[Worker-Main-10/INFO] [co.ex.sw.SwiftJavaMod/]: CALLING SWIFT FROM FORGE
[Worker-Main-10/INFO] [co.ex.sw.SwiftJavaMod/]: SWIFT RESULT >> Hello! from Swift
```

確認できた呼び出し経路:

```text
Minecraft Forge
  ↓
Forge MOD Java code
  ↓
swift-java generated Java bindings
  ↓
JNI
  ↓
libSwiftJavaMod.dylib
  ↓
Swift code
```

## 環境

- Minecraft Forge: `1.21.11-61.1.0`
- Java: 21
- Swift: 6.3
- swift-java: JNI mode
- OS: macOS / Apple Silicon

## ディレクトリ構成

Forge MOD プロジェクトのルートに SwiftPM の `Package.swift` も置く。

```text
sample_mod/
├── build.gradle
├── settings.gradle
├── Package.swift
├── Sources/
│   └── SwiftJavaMod/
│       ├── SwiftJavaMod.swift
│       └── swift-java.config
└── src/
    └── main/
        ├── java/
        └── resources/
```

## Swift Package

Swift 側は library package として作成する。

```bash
swift package init --type library
```

パッケージ名・ターゲット名は `SwiftJavaMod` にしている。

## swift-java.config

配置場所:

```text
Sources/SwiftJavaMod/swift-java.config
```

内容例:

```json
{
  "javaPackage": "com.example.swiftjavamod.swift",
  "mode": "jni",
  "enableJavaCallbacks": true,
  "logLevel": "debug"
}
```

この設定により、Swift 側の公開APIから以下のような Java バインディングが生成される。

```text
com.example.swiftjavamod.swift.SwiftBridge
```

## Swift 側コード例

```swift
import SwiftJava

public enum SwiftBridge {
    public static func hello() -> String {
        "Hello! from Swift"
    }
}
```

## Swift build

`swift-java` の plugin が内部で Gradle を実行するため、通常の `swift build` では失敗する場合がある。

そのため、ビルド時は `--disable-sandbox` を付ける。

```bash
swift build --disable-sandbox
```

生成物確認:

```bash
find .build -name "*.dylib"
```

例:

```text
.build/arm64-apple-macosx/debug/libSwiftJava.dylib
.build/arm64-apple-macosx/debug/libSwiftJavaMod.dylib
```

## Gradle 設定

### jextract タスク

`swift build --disable-sandbox` を Gradle から実行するためのタスク。

```groovy
def jextract = tasks.register('jextract', Exec) {
    commandLine 'swift', 'build', '--disable-sandbox'
    outputs.dir file(".build/plugins/outputs/sample_mod/SwiftJavaMod/destination/JExtractSwiftPlugin/src/generated/java")
}
```

このタスクによって、swift-java plugin が Java バインディングを生成する。

## sourceSets

Forge MOD 本体に、swift-java が生成した Java と SwiftKitCore の Java ランタイムを取り込む。

```groovy
sourceSets.main.resources { srcDir 'src/generated/resources' }

sourceSets {
    main {
        java {
            srcDir jextract
            srcDir '.build/checkouts/swift-java/SwiftKitCore/src/main/java'
        }
    }
}
```

役割:

```text
srcDir jextract
  → swift-java が生成した Java バインディングを MOD 本体に入れる

srcDir '.build/checkouts/swift-java/SwiftKitCore/src/main/java'
  → org.swift.swiftkit.core.* を MOD 本体に入れる
```

`SwiftKitCore` を `implementation files(...)` のように外部 classpath として入れると、Forge / ModLauncher の classloader 差により JNI 呼び出しで失敗した。

そのため、現状は MOD 本体と同じ sourceSet に含める構成にしている。

## compileJava との依存関係

```groovy
tasks.compileJava {
    dependsOn jextract
}
```

意味:

```text
compileJava
  ↓
jextract
  ↓
swift build --disable-sandbox
  ↓
swift-java が Java を生成
  ↓
生成 Java を含めて Java compile
```

`runClient` でも `compileJava` が必要になるため、結果として `./gradlew runClient` 実行時にも Swift 側の生成処理が走る。

## runClient の JVM 引数

```groovy
register('client') {
    jvmArgs.add('-XstartOnFirstThread')
    jvmArgs.add('--enable-native-access=ALL-UNNAMED')
    jvmArgs.add("-Djava.library.path=${projectDir}/.build/arm64-apple-macosx/debug")
}
```

### `-XstartOnFirstThread`

macOS で Minecraft / LWJGL / GLFW を起動するために必要。

### `--enable-native-access=ALL-UNNAMED`

Java 21 以降の native access 警告対策。

### `-Djava.library.path=...`

JVM に Swift の `.dylib` 探索先を教える。

`swift-java` の生成 Java は内部で以下を呼ぶ。

```java
SwiftLibraries.loadLibraryWithFallbacks("SwiftJava");
SwiftLibraries.loadLibraryWithFallbacks("SwiftJavaMod");
```

そのため、以下の dylib が存在するディレクトリを `java.library.path` に入れる必要がある。

```text
.build/arm64-apple-macosx/debug/libSwiftJava.dylib
.build/arm64-apple-macosx/debug/libSwiftJavaMod.dylib
```

環境によっては以下の場合もある。

```text
.build/debug/libSwiftJava.dylib
.build/debug/libSwiftJavaMod.dylib
```

`sourceSets` は Java ソースをコンパイル対象に追加する設定で、`java.library.path` は実行時に `.dylib` を探す設定。役割が違うため両方必要。

## Java 側から Swift を呼ぶ例

```java
import com.example.swiftjavamod.swift.SwiftBridge;

LOGGER.info("CALLING SWIFT FROM FORGE");
String result = SwiftBridge.hello();
LOGGER.info("SWIFT RESULT >> {}", result);
```

成功時ログ:

```text
CALLING SWIFT FROM FORGE
SWIFT RESULT >> Hello! from Swift
```

## 実行

```bash
./gradlew clean runClient --no-configuration-cache
```

成功時のログ例:

```text
[Worker-Main-10/INFO] [co.ex.sw.SwiftJavaMod/]: HELLO FROM COMMON SETUP
[Worker-Main-10/INFO] [co.ex.sw.SwiftJavaMod/]: CALLING SWIFT FROM FORGE
[Worker-Main-10/INFO] [co.ex.sw.SwiftJavaMod/]: SWIFT RESULT >> Hello! from Swift
[Worker-Main-10/INFO] [co.ex.sw.SwiftJavaMod/]: DIRT BLOCK >> minecraft:dirt
[Worker-Main-10/INFO] [co.ex.sw.SwiftJavaMod/]: The magic number is... 42
[Worker-Main-10/INFO] [co.ex.sw.SwiftJavaMod/]: ITEM >> minecraft:iron_ingot
[Worker-Main-11/INFO] [co.ex.sw.SwiftJavaMod/]: HELLO FROM CLIENT SETUP
[Worker-Main-11/INFO] [co.ex.sw.SwiftJavaMod/]: MINECRAFT NAME >> Dev
```

`Realms` 関連の認証エラーや、モデル不足の警告は今回の Swift 呼び出し確認とは別件。


## トラブルシュート

### `swift build` が sandbox 制約で失敗する

エラー例:

```text
Gradle could not start your build.
java.net.SocketException: Operation not permitted
```

発生例:

```bash
swift build
```

原因:

`swift-java` は内部で Gradle を起動して `SwiftKitCore` をビルドする。

SwiftPM の plugin はデフォルトで sandbox 内で実行されるため、Gradle が使用するソケット通信やファイルロック処理が拒否される場合がある。

対処:

```bash
swift build --disable-sandbox
```

Forge MOD との連携環境では、通常の `swift build` ではなく `--disable-sandbox` を付けたビルドを推奨。

### Minecraft Forge クラスを wrap すると依存クラス不足で失敗する

例:

```text
java.lang.NoClassDefFoundError: io/netty/buffer/ByteBuf
```

または:

```text
java.lang.NoClassDefFoundError: io/netty/util/ReferenceCounted
```

原因:

`swift-java` の wrapper generator は Java Reflection を利用して型情報を解析する。

Minecraft Forge のクラスは多数のライブラリに依存しており、対象クラスだけを classpath に追加しても解析時に関連クラスのロードが発生する。

そのため、対象クラスが存在していても依存ライブラリが不足していると wrapper 生成に失敗する。

例:

```text
Attributes
  ↓
Holder<Attribute>
  ↓
Netty
  ↓
ByteBuf
  ↓
ReferenceCounted
```

対処:

不足しているクラスを含む jar を Gradle キャッシュから探し、classpath に追加する。

例:

```bash
find ~/.gradle/caches -name "*.jar" -exec sh -c '
for jar do
  if jar tf "$jar" 2>/dev/null | grep -q "io/netty/buffer/ByteBuf.class"; then
    echo "$jar"
  fi
done
' sh {} +
```

今回確認できた追加依存:

```text
io.netty:netty-buffer:4.2.7.Final
io.netty:netty-common:4.2.7.Final
```

### Minecraft の Attribute を Swift から参照できることを確認

以下の wrapper 生成に成功。

```java
net.minecraft.world.entity.ai.attributes.Attributes
net.minecraft.world.entity.ai.attributes.Attribute
net.minecraft.core.Holder
```

生成例:

```swift
Attributes.javaClass.MOVEMENT_SPEED
```

型:

```swift
Holder<Attribute>
```

Attribute の API も Swift から呼び出せる。

```swift
let holder = Attributes.javaClass.MOVEMENT_SPEED
let attribute = holder.value()

print(attribute.getDescriptionId())
print(attribute.getDefaultValue())
```

これにより Forge / Minecraft のレジストリオブジェクトを Swift 側から取得できることを確認した。

### Minecraft の Attribute を Swift から変更できることを確認

`LivingEntity` と `AttributeInstance` の wrapper を生成し、Swift 側から Attribute を変更できることを確認した。

利用した API:

```swift
let movementSpeedAttribute = try! JavaClass<Attributes>().MOVEMENT_SPEED

guard let movementSpeed = livingEntity.getAttribute(movementSpeedAttribute) else {
    return
}

movementSpeed.setBaseValue(0.5)
```

確認した呼び出し経路:

```text
Java (Forge Event)
  ↓
SwiftBridge.applyMovementSpeedAttribute(...)
  ↓
Swift
  ↓
LivingEntity.getAttribute(...)
  ↓
AttributeInstance.setBaseValue(...)
  ↓
Minecraft Attribute 更新
```

実際にプレイヤーへ適用したところ、移動速度の変化をゲーム内で確認できた。

これにより、Swift 側から Minecraft API を呼び出し、Attribute の取得だけでなく変更も可能であることを確認した。

今後は `setBaseValue` だけでなく、`AttributeModifier` を利用した加算・乗算系の変更も検証予定。

### `org.swift.swiftkit.core.*` が見つからない

エラー例:

```text
package org.swift.swiftkit.core does not exist
```

原因:

`SwiftBridge.java` が `SwiftKitCore` に依存している。

対処:

```groovy
srcDir '.build/checkouts/swift-java/SwiftKitCore/src/main/java'
```

を `sourceSets.main.java` に追加する。

### `UnsatisfiedLinkError` が出る

エラー例:

```text
java.lang.UnsatisfiedLinkError: com.example.swiftjavamod.swift.SwiftBridge.$hello()
```

確認:

```bash
nm -gU .build/arm64-apple-macosx/debug/libSwiftJavaMod.dylib | grep SwiftBridge
```

成功例:

```text
_Java_com_example_swiftjavamod_swift_SwiftBridge__00024hello__
```

このシンボルがあれば、Swift 側 dylib には JNI 関数が入っている。

### `libSwiftJava.dylib` が見つからない

原因:

`java.library.path` に SwiftPM のビルド出力ディレクトリが入っていない。

対処:

```groovy
jvmArgs.add("-Djava.library.path=${projectDir}/.build/arm64-apple-macosx/debug")
```

を `runClient` に追加する。

### `runClient` が不安定な場合

まず Swift 側を単体でビルドする。

```bash
swift build --disable-sandbox
```

その後、Gradle 側を configuration cache 無効で起動する。

```bash
./gradlew clean runClient --no-configuration-cache
```

## よく使う確認コマンド

### 生成 Java 確認

```bash
find .build/plugins/outputs -name "*.java"
```

### dylib 確認

```bash
find .build -name "*.dylib"
```

### JNI シンボル確認

```bash
nm -gU .build/arm64-apple-macosx/debug/libSwiftJavaMod.dylib | grep SwiftBridge
```

### JVM 引数確認

```bash
./gradlew runClient --info --no-configuration-cache | grep java.library.path
```

## 現在の構成まとめ

```text
MOD Java source
  + swift-java generated Java
  + SwiftKitCore Java
  ↓
compileJava
  ↓
Forge MOD
  ↓
java.library.path で dylib 探索
  ↓
libSwiftJava.dylib
libSwiftJavaMod.dylib
  ↓
Swift code
```