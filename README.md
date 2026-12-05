# java-file-space-manager-clone

Java 25 の領域ベースのファイル操作ライブラリです。ファイル操作は
`FileSpaceManager` と `SpacePath` を使い、機能 ID は `ExecutionContext.FUNCTION_ID`
に束縛します。

```java
var config = new FileSpacesConfig(
    List.of(new BaseDirectory("app", Path.of("/var/app/files"))),
    List.of(SpaceDefinition.temp("app", "temp"),
            SpaceDefinition.function("IMPORT", "app", "import")),
    List.of());
var spaces = FileSpaces.initialize(config);

ScopedValue.where(ExecutionContext.FUNCTION_ID, "IMPORT").run(() -> {
    try (var manager = spaces.openManager()) {
        var file = manager.currentSpace().path("data/input.txt");
        manager.write(file, "hello".getBytes(StandardCharsets.UTF_8), false);
    }
});
```

基底ディレクトリは初期化前に作成してください。一時領域は払い出した
`FileSpaceManager` を閉じると削除されます。検証とファイル操作の間に別のプロセスが
リンクなどを差し替える競合は防げないため、領域の配下に書き込むのはこのアプリだけ
とする必要があります。

Java 25 を使い、`./gradlew clean check` で検査します。テストには NullAway の
正常・違反コードのコンパイル検証も含まれます。