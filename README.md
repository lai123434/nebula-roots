# Nebula Roots（星云树根）

Minecraft **1.20.1 Fabric** 模组：让树从树干基部向外长出 **1–3 条连续 5 格的长树根**（巨樱花树 4 条），并把旧存档里「树干周围围一圈 8 块」的环形根自动迁移成长根。配套 **NebulaCream** 蒸汽奇幻材质包（5.5.0 起树叶模型大幅降面优化卡顿）与 AI 自动试玩工具。

- 模组版本：**1.5.5**（2026-12-26）
- 材质包：**NebulaCream 5.5.0 SteamFantasyOverworld**（mc1.20.1）
- 模组 ID / 包名：`nebula_roots` / `com.nebula.roots`
- 许可证：MIT（见 `mod/LICENSE`）

## 功能

### 1. 长根世界生成（1.5.0 起）
- 每棵自然树从树干基部放射 **1–3 条根**（巨樱花 4 条），**每条连续占据 5 格** `*_wood`。
- 贴地生成、随坡上下 1 格；优先朝不出区块的方向延伸，避免被区块边界截短。
- 根块使用专属根皮贴图与根形台阶碰撞体（1.4.0 起，非整格隐形墙）。

### 2. 旧存档自动迁移（1.5.1–1.5.5）
- 玩家附近区块加载后，`RootRepair` 以「树干」为单位扫描旧环形根（3×3 一圈 ≥6 块），自动转换为 1–3 条 5 格长根，并清理悬空/残留根块（含藤蔓、发光地衣）。
- 已整理的树干坐标记录在存档根目录 **`nebula_roots_migrated_v3.txt`**（纯文本，每 60 tick 有新登记即原子写盘；1.5.5 修复了旧版 PersistentState 因客户端秒退从未落盘、导致每轮全量重摆的问题）。
- 迁移只做一次；被邻树挡住只能长 2–4 格、或相邻树的长根首尾相接，都属于正常地形截断，不会反复重摆。

### 3. 性能（NebulaCream 5.5.0）
- 树叶 3D 花团模型从每块 28 元素 / 168 面降到 **2 元素 / 12 面（约 14× 降面）**，变体 3 个，取消 3D 花团；巨樱花花瓣 52→18 处。
- 同机软件渲染森林固定点帧率：5.4.0 中位 **7 fps** → 5.5.0 **12–15 fps**。

## 下载

> 仓库 Release 由 tag 工作流构建；当前构建产物可通过以下直链下载（2026-12-26 上传，校验值见下）：

| 文件 | 大小 | SHA-256 前缀 | 下载 |
|---|---:|---|---|
| nebula-roots-1.5.5.jar | 33,050 B | `1ac03c4a1820fa79` | https://aka.doubaocdn.com/s/jCHH7tzxXm |
| NebulaCream-5.5.0-SteamFantasyOverworld-mc1.20.1.zip | 8,511,747 B | `19008e2a45b3f54d` | https://aka.doubaocdn.com/s/zBHBTPPMZv |
| ai_player.py（AI 试玩脚本） | 60,788 B | `1dc32fb249808ab6` | https://aka.doubaocdn.com/s/1fVg2trYaA |

## 安装

1. 安装 Fabric Loader 0.15+（1.20.1）与 Fabric API。
2. 把 `nebula-roots-1.5.5.jar` 放进 `.minecraft/mods/`。
3. 把 `NebulaCream-5.5.0-...zip` 放进 `.minecraft/resourcepacks/`，在游戏内「选项 → 资源包」启用。
4. 进入旧存档后，聊天栏会出现「旧树根整理：环形根→长根 N 棵」的进度提示；迁移在玩家周围 8 个区块半径内分批进行，属正常现象。

## 从源码构建

需要 **JDK 17** 与 **Gradle 8.14+**（工程未提交 wrapper jar）：

```bash
cd mod
gradle build --offline   # 或 gradle build
# 产物：mod/build/libs/nebula-roots-<version>.jar
```

## AI 自动试玩

`ai_player.py` 配合观察桥模组（nebula-agent-bridge）在无头客户端里自动进场、走路、测碰撞、挖根、跑新地区森林并生成 23 张实拍报告。判定规则：单块 26 邻域同种根 ≥5 才算旧环残留（密林里两条长根相接是正常的）。脚本体积较大（60 KB），随上方下载直链分发。

## 目录

- `mod/`：Fabric 模组源码（`com.nebula.roots`，含 `src/main/resources` 数据与资源）
- `docs/CHANGELOG.md`：版本迭代摘要（完整 §一–§二十一 记录见[交付 README 直链](https://aka.doubaocdn.com/s/mNIk58GCAS)）
- `docs/SELF_CHECK_PROMPT.md`：多维度自检提示词清单
- `.github/workflows/release.yml`：打 `v*` tag 自动构建并发布 jar

## 说明

- 地表花草的世界生成密度在 5.5.0 中**未调整**（本轮只做树叶几何减面与花瓣收敛）。
- 仓库暂未托管 jar/zip 二进制与 `icon.png`（平台文本接口限制），以上方直链为准；如需正式 GitHub Release，可在网页端上传资产，或配置 git 凭据后推送。
- 本项目采用 MIT 许可证，见 `mod/LICENSE`。
