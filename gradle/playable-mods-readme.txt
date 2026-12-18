CubeTale 游玩 Mod 集合

运行环境为 Minecraft ${minecraftVersion}、NeoForge ${neoVersion}、Java 21。
将本目录全部 JAR 复制到对应客户端实例的 mods 文件夹。
更新已有实例时，请先移除同名 Mod 的旧版本，再复制本目录当前版本。

客户端请同时安装超维救援主包和 early-window JAR。默认配置首次启动直接显示星空。
已关闭首窗或已选其他提供器时保留玩家设置。仅在自动切换前备份 config/cubetale-backups/fml.toml.original.bak。
卸载前在模组列表选择超维救援，进入配置，恢复 NeoForge 默认启动窗口。重启生效。
详情见 https://github.com/XxttCrystal/CubeTale/blob/main/docs/STARTUP.md

发行内容包含魔法库、方块传说魔法、超维救援及启动窗口组件，
以及 Curios、Combat Roll、Cloth Config、Player Animator、Jade、JEI、PlayerRevive 与 CreativeCore。
联机时服务端也需安装 PlayerRevive 和 CreativeCore。倒地与救援时间沿用 PlayerRevive 配置。
JEI 的 mezz_config 随原 JAR 内嵌加载。

全联动版有 12 个 JAR，最低组合有 7 个 JAR。两者选一即可。
从 CubeTale/Core 运行 gradlew.bat -PcubeTaleSuite exportPlayableMods exportMinimumMods。
Gradle 管理 build/mods_all_needed 和 build/mods_minimum，个人文件请另存。
