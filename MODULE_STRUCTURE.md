# TFlow 项目模块结构

## 模块依赖关系图

```
tflow (根项目)
├── base                              # 基础层
│   ├── tflow-build                   # 定义版本和构建插件
│   ├── tflow-bom                     # BOM 版本管理
│   └── tflow-common                  # 公共工具模块
├── function                          # 功能层
│   ├── tflow-web                     # Web 父模块
│   │   ├── tflow-web-core            # Web 核心配置（字段自动映射、多语言-时区、RestTemplate、参数转换、异常）
│   │   └── tflow-web-build           # 配置 Spring Boot 插件进行打包
│   ├── tflow-data                    # 数据层模块
│   ├── tflow-security                # 安全父模块
│   │   ├── tflow-security-resource-server       # OAuth2 资源服务器 (依赖 tflow-web-core)
│   │   ├── tflow-security-authorization-server  # OAuth2 授权服务器 (依赖 tflow-web-core)
│   │   └── tflow-security-extension              # 安全扩展聚合模块
│   │       ├── tflow-security-extension-api     # 登录/注册等扩展接口
│   │       ├── tflow-security-extension-core    # 扩展核心 (依赖 tflow-common)
│   │       └── tflow-security-extension-impl    # 扩展实现 (依赖 tflow-email)
│   ├── tflow-mybatis-plus            # MyBatis Plus 集成
│   ├── tflow-cache                   # 缓存模块 (Ehcache)
│   └── tflow-email                   # 邮件模块 (依赖 tflow-cache)
├── app                               # 应用层
│   ├── tflow-auth                    # 认证聚合模块 (依赖 authorization-server + resource-server + auth-db)
│   ├── tflow-auth-db                 # 认证数据库实现 (依赖 tflow-mybatis-plus)
│   └── tflow-auth-single             # 单点登录示例 (依赖 tflow-web-core + 安全扩展)
└── examples                          # 示例层
    ├── springboot-web                # Web 示例
    └── resource-server-demo          # 资源服务器示例
```

## 依赖关系详解

| 模块 | 内部依赖 | 外部依赖 |
|------|----------|----------|
| **tflow-common** | - | jackson-databind (provided), lombok |
| **tflow-web-core** | tflow-common | spring-boot-starter-web, spring-boot-starter-validation |
| **tflow-web-build** | - | spring-boot-maven-plugin |
| **tflow-data** | - | spring-context |
| **tflow-security-resource-server** | tflow-web-core | spring-boot-starter-oauth2-client, spring-boot-starter-oauth2-resource-server |
| **tflow-security-authorization-server** | tflow-web-core | spring-boot-starter-oauth2-authorization-server |
| **tflow-security-extension-api** | - | spring-security-core (provided), spring-security-web (provided), lombok |
| **tflow-security-extension-core** | tflow-common, tflow-security-extension-api | spring-security-core/web/config (provided), tomcat-embed-core (provided), jackson-databind |
| **tflow-security-extension-impl** | tflow-security-extension-api, tflow-email | spring-context (provided) |
| **tflow-mybatis-plus** | - | mybatis-plus-spring-boot4-starter, mysql-connector-j (runtime) |
| **tflow-cache** | - | ehcache, spring-context (provided) |
| **tflow-email** | tflow-cache | spring-context (provided), slf4j-api, lombok |
| **tflow-auth** | tflow-security-authorization-server, tflow-security-resource-server, tflow-auth-db | spring-security-test (test) |
| **tflow-auth-db** | tflow-mybatis-plus, tflow-web-core (optional) | spring-security-crypto (optional), spring-boot-starter-security (test) |
| **tflow-auth-single** | tflow-web-core, tflow-auth-db, tflow-security-extension-core, tflow-security-extension-impl | spring-boot-starter-security |
| **springboot-web** | tflow-web-core, tflow-data | lombok |
| **resource-server-demo** | tflow-security-resource-server | - |

## 架构分层

```
┌─────────────────────────────────────────────────────────┐
│                      examples (示例)                     │
├─────────────────────────────────────────────────────────┤
│                         app (应用层)                     │
│   ┌──────────────┬─────────────────┬──────────────────┐ │
│   │ tflow-auth   │ tflow-auth-db   │ tflow-auth-single│ │
│   └──────────────┴─────────────────┴──────────────────┘ │
├─────────────────────────────────────────────────────────┤
│                    function (功能层)                     │
│   ┌──────────────────────────────────────────────────┐  │
│   │ tflow-security (OAuth2)                          │  │
│   │   ├── authorization-server                       │  │
│   │   ├── resource-server                            │  │
│   │   └── security-extension                         │  │
│   │       ├── api / core / impl                      │  │
│   └──────────────────────────────────────────────────┘  │
│   ┌──────────────┐ ┌────────────┐ ┌────────────────┐    │
│   │ tflow-web    │ │ tflow-data │ │ tflow-mybatis  │    │
│   │  (web-core)  │ │            │ │   -plus        │    │
│   └──────────────┘ └────────────┘ └────────────────┘    │
│   ┌──────────────┐ ┌────────────────────────────────┐   │
│   │ tflow-cache  │ │ tflow-email                    │   │
│   └──────────────┘ └────────────────────────────────┘   │
├─────────────────────────────────────────────────────────┤
│                      base (基础层)                       │
│   ┌──────────────┐ ┌────────────┐ ┌────────────────┐    │
│   │ tflow-build  │ │ tflow-bom  │ │ tflow-common   │    │
│   └──────────────┘ └────────────┘ └────────────────┘    │
└─────────────────────────────────────────────────────────┘
```

## 依赖规则

1. **层级约束**: 上层模块可依赖下层模块，同层模块可相互依赖
   - `app` → `function` → `base`
   - `examples` → `function`

2. **可选依赖**: 使用 `<optional>true</optional>` 标记，提示使用者按需引入
   - `tflow-auth-db` → `tflow-web-core` (可选)
   - `tflow-auth-db` → `spring-security-crypto` (可选)

3. **provided 依赖**: 仅编译时需要，运行时由容器提供
   - `tflow-common` → `jackson-databind`
   - `tflow-cache` / `tflow-email` → `spring-context`
   - 安全扩展模块 → Spring Security 相关 (provided)

## 版本信息

- **Java**: 17
- **Spring Boot**: 4.0.7
- **Spring Cloud**: 2025.1.0
- **Spring Cloud Alibaba**: 2025.1.0.0
- **MyBatis Plus**: 3.5.17
- **Guava**: 33.6.0-jre
- **Ehcache**: 3.11.1
