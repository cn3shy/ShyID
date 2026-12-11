# ShyID 前端 Element Plus 重构设计

> 状态：已确认（用户口头批准设计）
> 日期：2026-12-11
> 范围：`web/` 前端 UI 库迁移；后端零改动

## 0. 背景与决策

- 现状：15 个视图全部为手写自定义 CSS（粉色品牌主题）；`naive-ui` 在 `package.json` 中声明但从未使用。
- 用户决策：
  1. **全站统一**改用 Element Plus（登录/注册、个人中心、管理台全部迁移）。
  2. **保留粉色品牌主题**（`--color-beacon` #d9557e 等现有 token 通过 CSS 变量桥接）。
  3. 推进方式：**方案 A 全量一次性替换**，不留两套 UI 并存的过渡态；后续 S2–S7 切片新页面直接使用 EP 组件。
- 同步变更：design.md 2.1 中「管理台 Naive UI」改为「管理台 Element Plus」；README 技术栈表同步。

## 1. 依赖与构建

- 移除依赖：`naive-ui`。
- 新增依赖：`element-plus`、`@element-plus/icons-vue`、`unplugin-auto-import`、`unplugin-vue-components`（dev）。
- `vite.config.ts` 配置 `AutoImport({ resolvers: [ElementPlusResolver()] })` 与 `Components({ resolvers: [ElementPlusResolver()] })`，实现组件与 API 按需注入；`main.ts` 不 `app.use(ElementPlus)`。
- 命令式组件样式：入口手动引入 `element-plus/es/components/message/style/css` 与 `message-box/style/css`，避免按需样式遗漏。
- `tsconfig` / `env.d.ts`：确认 `auto-imports.d.ts` / `components.d.ts` 生成路径被包含，vue-tsc 通过。

## 2. 品牌主题桥接（纯 CSS 变量，不引入 Sass）

新增 `web/src/styles/element-theme.css`，在 `main.ts` 中于 `tokens.css` 之后引入：

- `--el-color-primary: #d9557e`（= `--color-beacon`）。
- 派生色阶（light-N = N0% 白 + 其余主色；dark-2 = 20% 黑）：
  - `--el-color-primary-light-3: #e588a5`
  - `--el-color-primary-light-5: #ecaabe`
  - `--el-color-primary-light-7: #f4ccd8`
  - `--el-color-primary-light-8: #f7dde5`
  - `--el-color-primary-light-9: #fbeef2`
  - `--el-color-primary-dark-2: #ae4465`
- 中性色对齐现有 token：
  - `--el-text-color-primary: #2c1b24`（ink）
  - `--el-text-color-regular: #6d5a62`（silt）
  - `--el-border-color: #edd3dc`（line）
  - `--el-border-color-light: #f4e1e8`
  - `--el-fill-color-blank: #fff8fa`（surface）
  - `--el-bg-color: #fff8fa`
- `--el-border-radius-base: 3px`（= `--radius-control`）；danger 用 `--color-reef` #a32e3e、success 用 `--color-jade` #2f6b62。
- `tokens.css` 保留为品牌 token 唯一来源；`base.css` 精简为全局字体/背景/排版基础；`admin.css` 删除被 EP 取代的表格、按钮、分页、工具栏样式，仅保留页面级布局所需的少量类。

## 3. 组件替换对照

| 现状（自定义 CSS） | 替换为 Element Plus |
| --- | --- |
| `<table class="admin-table">` + 手写分页 | `el-table` + `el-table-column` + `el-pagination` |
| `.field` input/label | `el-form` + `el-form-item` + `el-input`，rules 前端校验（与后端规则一致：用户名 3–24 `[a-zA-Z0-9_-]`、密码 10–128、邀请码必填等） |
| `window.confirm` | `ElMessageBox.confirm`（禁用用户、重置密码、撤销会话/授权等确认） |
| `.form-error` / `.admin-message` 文本 | `ElMessage.error/success`；一次性临时密码改 `ElMessageBox.alert`（含 code 展示） |
| `.status-on/.status-off` | `el-tag`：ACTIVE=success、DISABLED=danger、角色/来源标签默认 |
| 「正在读取…」/ 空表格行 | `v-loading` + `el-empty` |
| AdminLayout 侧边导航 | `el-menu`（router 模式，activeRoute 高亮）+ 顶部品牌区 |
| 登录/注册/改密的提交按钮 | `el-button type="primary"` + `:loading` |

不动的部分：路由表、`api/`、`stores/`、CSRF 处理、AuthLayout / AccountLayout 骨架与品牌文案排版（kicker + 标题 + 副文案保留）、BrandWindow 组件、全部 2.4 文案规则文案（Shy友 / 光点罐 / 亮一下 / Shy港等）。

## 4. 错误与状态处理

- `ApiError.message` 统一经 `ElMessage.error` 弹出；网络异常给固定文案。
- 提交按钮统一 `loading` 防重复提交。
- 表单校验失败由 EP rules 呈现，错误信息文案与现有中文文案保持一致风格。

## 5. 测试与验收

- `pnpm --dir web build` 通过（含 vue-tsc 类型检查）。
- `web/e2e/smoke.spec.ts` 更新选择器以适配 EP 渲染后的 DOM；本地跑通 Playwright smoke。
- 手动验收 15 个视图：登录、注册、改密、个人中心 4 页、管理台 7 页 + NotFound。
- 文档同步：根目录 design.md 2.1（Naive UI → Element Plus）、README 技术栈表。

## 6. 明确不做

- 不引入 Sass / 换肤 / 暗色模式。
- 不做组件薄封装层（AppButton 等）。
- 不改后端、API、路由结构。
- 不趁重构新增功能（MFA、徽章页等未完成工作另行按切片推进）。
