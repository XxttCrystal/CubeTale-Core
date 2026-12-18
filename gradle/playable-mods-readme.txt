CubeTale 游玩 Mod 集合

运行环境为 Minecraft ${minecraftVersion}、NeoForge ${neoVersion}、Java 21。
将本目录全部 JAR 复制到对应客户端实例的 mods 文件夹。
更新已有实例时，请先移除同名 Mod 的旧版本，再复制本目录当前版本。

冷启动末地窗口使用独立的 early-window JAR。
在游戏实例的 config/fml.toml 中设置以下两项，然后重新启动客户端。
earlyWindowControl = true
earlyWindowProvider = "cubetale_end_margin"

发行内容包含魔法库、方块传说魔法、超维救援及启动窗口组件，
以及 Curios、Combat Roll、Cloth Config、Player Animator、Jade、JEI、PlayerRevive 与 CreativeCore。
联机时服务端也需安装 PlayerRevive 和 CreativeCore。倒地与救援时间沿用 PlayerRevive 配置。
JEI 的 mezz_config 随原 JAR 内嵌加载。

全联动版有 12 个 JAR，最低组合有 7 个 JAR。两者选一即可。
从 CubeTale/Core 运行 gradlew.bat -PcubeTaleSuite exportPlayableMods exportMinimumMods。
Gradle 管理 build/mods_all_needed 和 build/mods_minimum，个人文件请另存。
