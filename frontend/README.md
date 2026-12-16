# ExpiryMate 前端

前端应用单独位于本目录，采用 Vue 3 单文件组件、JavaScript ES Modules、Vite 5 和自定义 CSS。页面采用 PC 优先布局，同时支持手机窄屏；目前实现总览、物品列表、按分类/位置/关键词组合筛选与排序、新增/编辑/删除、库存增减、处理状态管理、提醒预览和提醒偏好设置。库存归零后自动标记为已用完；已用完、已丢弃和已处理的记录可在“已处理”筛选中查看或重新启用。提醒偏好包括开关、提前天数和每日检查时间；本地模式保存到浏览器，API 模式保存到后端。

## 启动

```powershell
npm install
npm run dev
```

打开 Vite 输出的本地地址（默认 `http://localhost:5173`）。生产构建：

```powershell
npm run build
npm run preview
```

## 数据模式

网页默认使用当前主机的 8080 端口访问后端。需要指定其他地址时，可在本机的 `.env.local` 中设置 `VITE_API_BASE_URL`。

```dotenv
VITE_API_BASE_URL=http://localhost:8080
```

物品接口为 `/api/v1/lists/{listId}/items`。浏览器通过会话 Cookie 登录，跨域时后端需允许相应来源和凭据。Android 使用原生 HTTP 和设备绑定，支持系统临期通知。构建和启用步骤见 [Android 使用说明](README-android.md)。

## 主要目录

```text
src/
├─ App.vue              # PC 首页与物品录入交互
├─ main.js              # Vue 应用入口
├─ styles.css           # 视觉系统与响应式规则
└─ services/items.js    # API / 本地演示数据适配层
```

## 说明

应用内提醒按当前清单展示。Android 的“今日提醒”汇总账号已加入的所有清单。浏览器 Web Push 暂未接入。
