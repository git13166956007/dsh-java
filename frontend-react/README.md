# Aster Studio 前端

**简体中文** | [English](README.en.md)

React、TypeScript 和 Vite 实现的 Aster Studio 界面。完整的环境要求、数据库和后端启动步骤见[项目 README](../README.md)。

## 开发

需要 Node.js 22.12 或更高版本。先在项目根目录启动后端，再在本目录执行：

```bash
npm ci
npm run dev
```

访问 <http://localhost:5174>。开发服务器默认将 `/api` 代理到 `http://localhost:18080`；可用 `VITE_API_TARGET` 指定其他后端地址。

## 检查与构建

```bash
npm run lint
npm run build
npm run preview
```

构建产物保存在 `dist/`；`preview` 用于本地预览构建产物。
