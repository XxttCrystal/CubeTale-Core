# CubeTale Core · 方块传说核心库

[项目集合](https://github.com/XxttCrystal/CubeTale) · [安装与联动](https://github.com/XxttCrystal/CubeTale/blob/main/docs/INSTALL.md) · [开发指南](https://github.com/XxttCrystal/CubeTale/blob/main/docs/BUILD.md) · [MIT](LICENSE)

Minecraft **1.21.1** · NeoForge **21.1.264** · Java **21**

为法术提供从发起、选取目标、吟唱到结算和中断的一套服务端管线。实现一个新法术时，可以复用现有的目标判定、资源消耗、冷却和多段连招。正式法术示例在 [Magic](https://github.com/XxttCrystal/CubeTale-Magic)，角色应用在 [超维救援](https://github.com/XxttCrystal/CubeTale-DimensionalRescue)。

**0.1.13** · `cube_tale_magic_lib` · 工程名 `CubeTaleMagicLib` · 必需 Curios 9.5.1+1.21.1

## 治疗来源与流血

通过 `Vitality.healFrom` 记录治疗者与目标。正数治疗即使遇到满血目标也会触发 [AttributedHealEvent](src/main/java/com/xxttcrystal/cube_tale_magic_lib/api/vitality/AttributedHealEvent.java)，事件中的前后生命值不含黄心。流血每秒直接扣除与等级相同的生命值，保留来源与救命机制，不消耗黄心、不击退、不中断吟唱。

## 射弹与暴击

`cube_tale_magic_lib:projectile_damage_bonus` 以 1 代表 100%。射弹发射时记录倍率，直接命中时乘入伤害。已经把倍率纳入技能公式的武器，应在该次攻击的快照中将倍率设为 1，避免重复增幅。`cube_tale_magic_lib:crit_damage_multiplier` 默认 1.5，暴击判定沿用原规则。

旧存档中没有迁移标记的射弹基础值 0、暴伤基础值 1 会按旧默认值升级，即使曾手动设为这两个数值。其他基础值和修饰符保留。旧射弹快照中的加值会加 1 转成倍率。新存档可保留显式的 0 和 1。

## 开发入口

| 任务 | 从这里读起 |
| --- | --- |
| 实现法术与定义目标 | [Spell](src/main/java/com/xxttcrystal/cube_tale_magic_lib/api/spell/Spell.java) 和 [法术 API](src/main/java/com/xxttcrystal/cube_tale_magic_lib/api/spell) |
| 从物品、按键或 AI 触发 | [SpellCaster](src/main/java/com/xxttcrystal/cube_tale_magic_lib/api/spell/SpellCaster.java) |
| 追踪服务端施法、中断和清理 | [SpellPipeline](src/main/java/com/xxttcrystal/cube_tale_magic_lib/spell/SpellPipeline.java) |
| 组织连段与重施窗口 | [SpellChain](src/main/java/com/xxttcrystal/cube_tale_magic_lib/api/spell/SpellChain.java) |
| 查找组件、伤害与形态接口 | [API 目录](src/main/java/com/xxttcrystal/cube_tale_magic_lib/api) |

Jade 可以显示实体生命信息，JEI 可以查询法术书学习方法。Combat Roll 与 PlayerRevive 分别接入翻滚和倒地状态。联动版本由 [Gradle 配置](gradle/integration-mods.gradle) 固定。

## 从源码构建

先安装 Git 和 JDK 21。总仓库固定三个项目的配套提交，使用 Core 提供的 Gradle Wrapper 构建。

```sh
git clone --recurse-submodules https://github.com/XxttCrystal/CubeTale.git
cd CubeTale/Core
./gradlew -PcubeTaleSuite :assemble
```

Windows PowerShell 中将 `./gradlew` 换成 `.\gradlew.bat`。在同一目录运行 `./gradlew -PcubeTaleSuite exportPlayableMods` 可导出包含联动的 12 个 JAR。运行 `exportMinimumMods` 可另取最低配置。

单独克隆本仓库也能执行 `./gradlew :assemble`，产物为 `build/libs/cube_tale_magic_lib-0.1.13.jar`。调试指令、测试法术和自动检查分属开发源集，不打入正式包。Gradle Wrapper 的许可见 [第三方说明](THIRD_PARTY.md)。
