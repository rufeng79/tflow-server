# tflow

- gitee : https://gitee.com/rufeng79/tflow-server
- github : https://github.com/rufeng79/tflow-server
- preview site : https://preview.dev.myservice.xin

[中文文档](README.zh.md)

A Java backend foundation for multi-tenant SaaS applications. Built on Spring Boot 4 / Spring Cloud, it ships authentication and authorization, tenant isolation, RBAC + data permissions, MFA, and a Flowable-based workflow engine. Business applications plug in through internal or external resource servers and share one gateway and one permission model.

Main Features
- OAuth2 authentication (Spring Security, Spring Authorization Server)
- RBAC authorization (Spring Security)
- Approval workflows (Flowable engine)
- Multi-tenancy (MyBatis-Plus tenant interceptor)
- Multi-timezone and multi-language support
- External app integration (based on Spring OAuth2 Resource Server)

The companion frontends are `tjava-admin-template` (admin console) and `example/**/*-ui` (sample business apps).

![Architecture](ARCHITECTURE.svg)

## Core Capabilities

- **Multi-tenancy**: Tenants are resolved from the request Host (internal apps) or a fixed tenant code (external apps). `TenantLineInnerInterceptor` uniformly injects `tenant_id` into SQL, isolating built-in tables by tenant.
- **Authentication & authorization**: OAuth2 / JWT (RS256), the gateway routes by path prefix, and resource servers locate their client by `spring.application.name` to check API permissions.
- **Fine-grained permissions**: Four layers — menu, button, API, and data. APIs use `@PreAuthorize`, data access uses `@DataPerm`; only the latter two are real security boundaries. See [`example/README.md`](example/README.md).
- **MFA**: TOTP / email / SMS factor binding and unbinding. Administrators can unbind a specific factor on behalf of a user; every operation is written to an audit log.
- **Workflow**: A BPMN engine based on Flowable 8.0.0 (Apache-2.0, commercially usable), with runtime tables sharded by `tenant_id` modulo and history tables by quarter (ShardingSphere).
- **Infrastructure**: Nacos for discovery and configuration, Redis / Redisson distributed locks, MyBatis-Plus, Liquibase for database versioning, and S3-compatible object storage (RustFS / MinIO / OSS / COS).

## Tech Stack

| Category | Choice |
| --- | --- |
| JDK / build | Java 17, Maven |
| Core framework | Spring Boot 4.0.7, Spring Cloud 2025.1.0, Spring Cloud Alibaba 2025.1.0.0 |
| Security | Spring Security, OAuth2, Nimbus JOSE JWT |
| Data | MySQL 8, MyBatis-Plus 3.5.17, ShardingSphere 5.5.2, Liquibase |
| Cache / registry | Redis, Redisson 3.51.0, Nacos |
| Workflow | Flowable 8.0.0 |
| Others | OpenFeign, EasyExcel, AWS SDK v2 (S3), P6Spy |

## Directory Structure

```
tflow/
├── function/                    # shared foundation modules
│   ├── tflow-cache/             # cache abstraction + Redisson locks
│   ├── tflow-common/            # utilities, Result, exceptions
│   ├── tflow-message/           # messaging
│   ├── tflow-mybatis-plus/      # tenant and data permission interceptors
│   ├── tflow-nacos/             # Nacos integration
│   ├── tflow-open-feign/        # Feign configuration
│   ├── tflow-web/               # web-core / web-server / web-client
│   └── tflow-security-resource-server/  # internal / external resource servers
├── app/                         # independently deployable services
│   ├── tflow-auth/              # authorization server
│   ├── tflow-sys/               # users, tenants, roles, permissions
│   ├── tflow-mfa/               # MFA factors and audit
│   ├── tflow-bpm/               # Flowable process engine
│   ├── tflow-gateway/           # Spring Cloud Gateway
│   └── tflow-uid/               # ID generation
├── example/                     # sample business apps (internal / external)
├── db/                          # Liquibase changelogs, one directory per service
├── deploy/                      # deployment scripts (e.g. RustFS)
├── .run/                        # IntelliJ Spring Boot run configurations
├── ARCHITECTURE.svg             # architecture diagram
└── pom.xml                      # parent POM with centralized versions
```

## Prerequisites

- JDK 17+
- Maven 3.9+
- MySQL 8
- Redis
- Nacos 2.x (discovery + configuration)
- Liquibase CLI and `dotenv-cli` (see [`db/README.md`](db/README.md))
- Optional: RustFS / MinIO for object storage (`deploy/rustfs/`)

## Database Initialization

Each service has its own database with Liquibase changesets under `db/<service>/`. Copy `.env.example` to `.env.dev`, adjust the connection settings, then run:

```bash
cd db/sys-server
dotenv -f .env.dev run liquibase update
# Repeat for auth-server / mfa-server / bpm-server
```

## Build and Run

```bash
# Full build
mvn clean package -DskipTests
```

Shared settings live in `application.yml`; local connection details (database credentials, JWK private key, etc.) live in `application-local.yml`. Run locally with the `local` profile. IntelliJ users can use the ready-made configurations in `.run/`.

**Startup order**: Nacos → MySQL / Redis → auth-server → sys-server → mfa-server / bpm-server / uid-server → gateway → sample apps.

| Service | Application name | Port |
| --- | --- | --- |
| gateway-server | gateway-server | 10000 |
| auth-server | auth-server | 19000 |
| sys-server | sys-server | 19001 |
| bpm-server | bpm-server | 19002 |
| mfa-server | mfa-server | 19003 |
| uid-server | uid-server | 19005 |
| internal-app-server (sample) | internal-app-server | 19006 |
| external-app-server (sample) | external-app-server | 19007 |

Gateway route prefixes: `/api/{service}/**` (admin console) and `/external/{service}/**` (tenant apps calling through the external app).

```bash
mvn -pl app/tflow-bpm/tflow-bpm-server -am test
```

## Design Documents

- [ARCHITECTURE.svg](ARCHITECTURE.svg) — overall architecture
- [MULTI_TENANT_DESIGN.md](MULTI_TENANT_DESIGN.md) — multi-tenancy design
- [BPM_ACTIVITY_DESIGN.md](BPM_ACTIVITY_DESIGN.md) — workflow activity design
- [MODULE_STRUCTURE.md](MODULE_STRUCTURE.md) — module structure (historical; refer to the root `pom.xml`)
- [example/README.md](example/README.md) — permission model examples
- [db/README.md](db/README.md) — database changes and rollbacks

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md)

## Frontend

- gitee : https://gitee.com/rufeng79/tflow-ui
- github : https://github.com/rufeng79/tflow-ui

## Videos

- bilibili : https://www.bilibili.com/video/BV1zKCLziErZ
- douyin : https://www.douyin.com/user/self?modal_id=7717544697010474281

## License

This project is dual-licensed:
- **Open Source License**: GNU Affero General Public License v3.0 (AGPL-3.0). You may use, modify and distribute this software under the terms of AGPL-3.0 for free.
- **Commercial License**: If you wish to use this software without the obligations of AGPL-3.0 (closed-source integration, proprietary SaaS, etc.), please contact us to obtain a commercial license.

See [`LICENSING.md`](LICENSING.md) and [`LICENSE.txt`](LICENSE.txt). Third-party dependencies (such as Flowable, Apache-2.0) are licensed under their own terms.
