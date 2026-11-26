# Vic's Point Blank 2.2.0 崩溃修复补丁

适用于 **Minecraft 1.21.1 + NeoForge** 的 `pointblank-neoforge-1.21-2.2.0.jar`。

## 修复的问题

1. **切物品崩溃**  
   `ClassCastException: BlockItem / PotionItem cannot be cast to GunItem`  
   常见于副手持枪、主手切到非枪物品时。

2. **主手持枪后无法切换热键栏**  
   双持“延迟切枪”逻辑在收枪动画未完成时拦截 `Inventory.selected`，导致滚轮/数字键切不了物品。

官方相关讨论：[pointblank-issues#73](https://github.com/vicmods/pointblank-issues/issues/73)

## 适用 / 不适用

| 项目 | 要求 |
|------|------|
| 游戏版本 | 1.21.1 |
| 加载器 | NeoForge |
| 模组文件 | `pointblank-neoforge-1.21-2.2.0.jar` |

其他版本请勿使用本补丁。

## 包内文件

| 文件 | 说明 |
|------|------|
| `README.md` | 本说明 |
| `一键修补.bat` | Windows 一键执行 |
| `PatchPointBlank.java` | 补丁源码（ASM 字节码修改） |
| `asm-9.10.1.jar` | 编译/运行依赖 |

本包 **不包含** Point Blank 模组本体，请自行准备合法获取的 jar。

## 使用方法

1. 安装 **JDK 21**（需带 `javac`）。
2. 解压本补丁包到任意目录。
3. 将自己的 `pointblank-neoforge-1.21-2.2.0.jar`：
   - **拖到** `一键修补.bat` 上，或
   - 复制到本目录后双击 `一键修补.bat`。
4. 成功后同目录会生成 `pointblank-neoforge-1.21-2.2.0.jar.bak`（原版备份）。
5. 把修补后的 jar 放回游戏的 `mods` 文件夹。
6. **完全退出**游戏后再启动（不要只重进世界）。

命令行示例：

```bat
一键修补.bat "D:\.minecraft\mods\pointblank-neoforge-1.21-2.2.0.jar"
```

## 修补了什么

| 类 / 方法 | 改动 |
|-----------|------|
| `GunClientState.tryDraw` | 物品不是 `GunItem` 时直接返回，不进入拔枪状态 |
| `DynamicGeoListener.getControllers` | 增加 `instanceof GunItem`，否则返回空 Map |
| `AmmoCount.get` | `fireModeInstance == null` 时不再 NPE |
| `GunHandSwapCoordinator` | 禁用延迟切槽 / 动作封锁（相关方法恒返回 `false`） |

## 副作用

切枪时不再等待“先收枪再切换”的过渡动画，改为**立即切换**热键栏。枪械射击、换弹等常规功能不受影响。

## 还原

用同目录的 `.jar.bak` 覆盖回原 jar 即可。

## 更新后怎么办

- 若官方发布了包含上述修复的新版本：删除修补版，改用官方 jar，不必再打补丁。
- 若仍是 2.2.0 且被安装器覆盖回原版：对**新的原版 jar** 再跑一次本补丁。

## 免责声明

- 本补丁为社区临时方案，非 Vic's Point Blank 官方发布。
- 请仅对你有权使用的模组文件打补丁；请勿二次分发改过的完整模组 jar。
- 使用前请自行备份存档与 mods；作者不对由此产生的任何损失负责。

## 反馈

若修补后仍崩溃，请提供：

- 完整 `crash-reports` 文本
- Point Blank / NeoForge / MC 版本号
- 是否使用了本包最新版补丁
