# 项目长期记忆

## 命名约定
- 项目名 `tflow`（原 `tjava`）：Maven groupId 为 `com.tflow`，所有 artifactId 以 `tflow-` 开头，Java 根包为 `com.tflow`。
- 新增模块/配置/文档时继续使用 `tflow`，不要引入旧的 `tjava` 命名。
- 工作区根目录名 `tjava-package-rename` 与 Git worktree 元数据路径是基础设施路径，不属于项目命名，不要改名。

## 跨服务请求头契约
- 网关解析 User-Agent 后写入 `X-Client-Type`：`mobile`（移动端）/ `web`（Web 端及无 UA），常量见 `com.tflow.function.common.constant.ClientTypeConstants`。
- auth-server 授权链未登录时按该头选登录页：`mobile` → `/login`，其余 → `/auth-server/user/login`。
