# KajiuliBot-Fabric-Server

KajiuliBot 的 **Fabric / Quilt** 适配仓库（v0.1.7）。

Quilt Loader 能直接加载 Fabric mod，所以这一个 jar 同时覆盖 Fabric 与 Quilt。

## 覆盖平台

- Fabric 1.21.8（`fabric.mod.json` 里 `minecraft: ~1.21.8`）
- Quilt（走 Fabric 兼容层）

## 构建

这是唯一需要 **JDK 25** 的仓库：fabric-loom 1.20.2 自身要求 JVM 25 才能跑 Gradle。

```bash
export JAVA_HOME=/path/to/jdk-25
./gradlew :server-Fabric:remapJar
```

产物：`server/Fabric/build/libs/KajiuliBot-Fabric-0.1.7.jar`

## 安装

1. 服务端装 **Fabric Loader + Fabric API**。
2. jar 放进 **`mods/`**（不是 plugins）。
3. 启动后配置在 `config/kajiulibot/config.yml`。

## 配置

只走 Redis，key 与其它系列一致。

## 更新检查

`https://github.com/kajiuli/KajiuliBot-Fabric-Server/releases`

## 许可

AGPL-3.0，见 `LICENSE`。
