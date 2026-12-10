# tflow

- gitee : https://gitee.com/rufeng79/tflow-server
- github : https://github.com/rufeng79/tflow-server
- 演示环境 : https://preview.dev.myservice.xin

[English](README.md)
一套面向多租户 SaaS 场景的 Java 后端基础框架。以 Spring Boot 4 / Spring Cloud 为底座，内置认证授权、租户隔离、RBAC + 数据权限、MFA、工作流（Flowable）等公共能力，业务应用通过内部 / 外部两类资源服务器接入，共用同一套网关与权限体系。

主要功能
- OAuth2 认证 （Spring Security、Spring Authorization Server）
- RBAC 授权 （Spring Security）
- 审核流程 （flowable 引擎）
- 多租户 （mybatis plus 多租户插件）
- 多时区、多语言
- 外部 APP 接入（基于 Spring OAuth2 Resource Server 的封装）

配套前端见 `tjava-admin-template`（管理后台）以及 `example/**/*-ui`（示例业务应用）。

![整体架构](ARCHITECTURE.svg)

## 核心能力

- **多租户**：租户由请求 Host（内部应用）或固定租户码（外部应用）识别；`TenantLineInnerInterceptor` 统一为 SQL 注入 `tenant_id`，内置表按租户隔离。
- **认证授权**：OAuth2 / JWT（RS256），网关按路径前缀路由，资源服务器按 `spring.application.name` 定位 client 并校验接口权限。
- **细粒度权限**：菜单、按钮、接口、数据四层权限；接口用 `@PreAuthorize`，数据用 `@DataPerm`，真正的安全边界是后两者。示例见 [`example/README.md`](example/README.md)。
- **MFA**：TOTP / 邮箱 / 短信因子绑定与解绑，管理员可代用户解绑指定因子，操作写入审计日志。
- **工作流**：基于 Flowable 8.0.0（Apache-2.0，可商用）的 BPMN 引擎，流程运行时表按 `tenant_id` 取模分表、历史表按季度分表（ShardingSphere）。
- **基础设施**：Nacos 注册与配置中心、Redis / Redisson 分布式锁、MyBatis-Plus、Liquibase 数据库版本管理、S3 协议对象存储（RustFS / MinIO / OSS / COS 通用）。

## 技术栈

| 类别 | 选型 |
| --- | --- |
| JDK / 构建 | Java 17、Maven |
| 核心框架 | Spring Boot 4.0.7、Spring Cloud 2025.1.0、Spring Cloud Alibaba 2025.1.0.0 |
| 安全 | Spring Security、OAuth2、Nimbus JOSE JWT |
| 数据 | MySQL 8、MyBatis-Plus 3.5.17、ShardingSphere 5.5.2、Liquibase |
| 缓存 / 注册中心 | Redis、Redisson 3.51.0、Nacos |
| 工作流 | Flowable 8.0.0 |
| 其他 | OpenFeign、EasyExcel、AWS SDK v2 (S3)、P6Spy |

## 目录结构

```
tflow/
├── function/                    # 公共基础模块
│   ├── tflow-cache/             # 缓存抽象 + Redisson 分布式锁
│   ├── tflow-common/            # 通用工具、Result、异常
│   ├── tflow-message/           # 消息
│   ├── tflow-mybatis-plus/      # 租户 / 数据权限拦截器
│   ├── tflow-nacos/             # Nacos 集成
│   ├── tflow-open-feign/        # Feign 配置
│   ├── tflow-web/               # web-core / web-server / web-client
│   └── tflow-security-resource-server/  # internal / external 资源服务器
├── app/                         # 可独立部署的服务
│   ├── tflow-auth/              # 认证服务器
│   ├── tflow-sys/               # 用户、租户、角色、权限
│   ├── tflow-mfa/               # MFA 因子与审计
│   ├── tflow-bpm/               # Flowable 流程引擎
│   ├── tflow-gateway/           # Spring Cloud Gateway
│   └── tflow-uid/               # ID 生成
├── example/                     # 示例业务应用（internal / external 各一套）
├── db/                          # Liquibase changelog，按服务分目录
├── deploy/                      # 部署脚本（如 RustFS）
├── .run/                        # IDEA Spring Boot 运行配置
├── ARCHITECTURE.svg             # 整体架构图
└── pom.xml                      # 父 POM，统一版本管理
```

## 环境准备

- JDK 17+
- Maven 3.9+
- MySQL 8
- Redis
- Nacos 2.x（注册中心 + 配置中心）
- Liquibase CLI 与 `dotenv-cli`（执行数据库变更，用法见 [`db/README.md`](db/README.md)）
- 可选：RustFS / MinIO（附件对象存储，配置见 `deploy/rustfs/`）

## 数据库初始化

各服务有独立的库，`db/<服务>/` 下存放 Liquibase 变更集。复制 `.env.example` 为 `.env.dev` 并修改连接信息后执行：

```bash
cd db/sys-server
dotenv -f .env.dev run liquibase update
# 其余 auth-server / mfa-server / bpm-server 同理
```

## 构建与启动

```bash
# 全量构建
mvn clean package -DskipTests
```

各服务配置放在 `application.yml`（公共）与 `application-local.yml`（本地连接信息，含数据库账号、JWK 私钥等），本地运行使用 `local` profile。IDEA 用户可直接用 `.run/` 下预设的运行配置。

**启动顺序**：Nacos → MySQL / Redis → auth-server → sys-server → mfa-server / bpm-server / uid-server → gateway → 示例应用。

| 服务 | 应用名 | 端口 |
| --- | --- | --- |
| gateway-server | gateway-server | 10000 |
| auth-server | auth-server | 19000 |
| sys-server | sys-server | 19001 |
| bpm-server | bpm-server | 19002 |
| mfa-server | mfa-server | 19003 |
| uid-server | uid-server | 19005 |
| internal-app-server（示例） | internal-app-server | 19006 |
| external-app-server（示例） | external-app-server | 19007 |

网关路由前缀：`/api/{service}/**`（管理后台）与 `/external/{service}/**`（租户业务应用经 external app 调用）。

```bash
mvn -pl app/tflow-bpm/tflow-bpm-server -am test
```

## 设计文档

- [ARCHITECTURE.svg](ARCHITECTURE.svg) — 整体架构
- [MULTI_TENANT_DESIGN.zh.md](MULTI_TENANT_DESIGN.zh.md) — 多租户设计
- [BPM_ACTIVITY_DESIGN.md](BPM_ACTIVITY_DESIGN.md) — 流程活动设计
- [MODULE_STRUCTURE.md](MODULE_STRUCTURE.md) — 模块结构（历史文档，以根 `pom.xml` 为准）
- [example/README.md](example/README.md) — 权限体系示例
- [db/README.md](db/README.md) — 数据库变更与回滚

## 贡献

参见 [CONTRIBUTING.zh.md](CONTRIBUTING.zh.md)

## 前端

- gitee : https://gitee.com/rufeng79/tflow-ui
- github : https://github.com/rufeng79/tflow-ui

## 视频介绍

- bilibili : https://www.bilibili.com/video/BV1zKCLziErZ
- douyin : https://www.douyin.com/user/self?modal_id=7717544697010474281

## 许可说明

本项目采用双许可模式：
- **开源许可：GNU Affero General Public License v3.0（AGPL‑3.0）**
  您可以在遵守 AGPL‑3.0 协议条款的前提下，免费使用、修改、分发本项目。
- **商业许可**：如果您希望不受 AGPL‑3.0 约束（闭源集成、私有 SaaS 分发等场景），请联系我们获取商业授权。

详情参见 [LICENSING.zh.md](LICENSING.zh.md) 与 [LICENSE.txt](LICENSE.txt)。第三方依赖（如 Flowable，Apache-2.0）按各自许可证授权。
