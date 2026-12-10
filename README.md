# tflow

A Java backend foundation for multi-tenant SaaS applications. Built on Spring Boot 4 and Spring Cloud, it ships authentication and authorization, tenant isolation, RBAC plus data permissions, MFA, and a Flowable-based workflow engine. Business applications plug in through internal or external resource servers and share one gateway and one permission model.

The companion frontends are `tjava-admin-template` (admin console) and `example/**/*-ui` (sample business apps).

[中文文档](README.zh.md)

![Architecture](ARCHITECTURE.svg)

## Key Features

- **Multi-tenancy**: tenants are resolved from the request Host (internal apps) or a fixed tenant code (external apps). `TenantLineInnerInterceptor` injects `tenant_id` into SQL uniformly, isolating built-in tables by tenant.
- **Authentication & authorization**: OAuth2 / JWT (RS256), the gateway routes by path prefix, and resource servers locate their client by `spring.application.name` to check API permissions.
- **Fine-grained permissions**: four layers — menu, button, API, and data. APIs use `@PreAuthorize`, data access uses `@DataPerm`; only the latter two are real security boundaries. See [`example/README.md`](example/README.md).
- **MFA**: TOTP / email / SMS factors with binding and unbinding. Administrators can unbind a specific factor on behalf of a user; every operation is written to an audit log.
- **Workflow**: Flowable 8.0.0 (Apache-2.0, commercially usable) BPMN engine. Runtime tables are sharded by `tenant_id` modulo 3 and history tables by quarter via ShardingSphere.
- **Infrastructure**: Nacos for discovery and configuration, Redis / Redisson distributed locks, MyBatis-Plus, Liquibase for database versioning, and S3-compatible object storage (RustFS / MinIO / OSS / COS).
- **Credentials returned by create endpoints**: tenant creation returns the admin's initial password; user creation and password reset return the new password. All are shown once in a frontend modal.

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

The sample apps also need demo data (see [`example/README.md`](example/README.md)):

```bash
mysql -uroot -p bpm_server < example/db/01-bpm-demo-ticket.sql
mysql -uroot -p sys_server < example/db/02-sys-demo-permission.sql
```

## Build and Run

```bash
# Full build (-am is required, otherwise ${revision} cannot be resolved)
mvn clean package -DskipTests

# A single service
mvn -pl app/tflow-sys/tflow-sys-server -am -DskipTests package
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

Gateway route prefixes: `/api/{service}/**` (admin console) and `/external/{service}/**` (tenant apps calling through the external app). Frontend dev proxies are configured in each UI's `config/proxy.ts`.

## Adding a New Business App

### 1. Create the project

Inherit `tflow-web-build` to produce a Spring Boot jar:

```xml
<parent>
    <groupId>com.tflow</groupId>
    <artifactId>tflow-web-build</artifactId>
    <version>${revision}</version>
    <relativePath>../../function/tflow-web/tflow-web-build/pom.xml</relativePath>
</parent>
```

### 2. Add the resource server dependency

```xml
<dependency>
    <groupId>com.tflow</groupId>
    <artifactId>tflow-security-resource-server</artifactId>
</dependency>
```

Use `tflow-security-internal-resource-server` or `tflow-security-external-resource-server` depending on how the app is exposed.

### 3. Add test dependencies

```xml
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-test</artifactId>
    <scope>test</scope>
</dependency>
<dependency>
    <groupId>org.springframework.security</groupId>
    <artifactId>spring-security-test</artifactId>
    <scope>test</scope>
</dependency>
```

### 4. Add optional dependencies

```xml
<dependency>
    <groupId>com.tflow</groupId>
    <artifactId>tflow-mybatis-plus</artifactId>
</dependency>
```

### 5. Default conventions

- MyBatis mapper XML location: `classpath*:/mapper/**/*.xml`
- Mapper interfaces: all interfaces extending `BaseMapper` under `com.tflow` are scanned automatically

Then define permission codes, guard each controller method with `@PreAuthorize`, and annotate mapper queries with `@DataPerm`. A complete four-layer example is in [`example/README.md`](example/README.md).

## Testing

Tests use Spring Boot 4 with JUnit 5, Mockito, and MockMvc. Activate the `bpm-test` profile to bypass the default security chain, and replace Feign clients with `@MockitoBean`.

### Test-only security configuration

```java
@Configuration
@Profile("bpm-test")
public class SecurityConfig {

    @Bean
    @Order(Ordered.HIGHEST_PRECEDENCE)
    public SecurityFilterChain securityFilterChain(HttpSecurity httpSecurity) throws Exception {
        httpSecurity
                .csrf(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(request -> request.anyRequest().authenticated());
        return httpSecurity.build();
    }

    @Bean
    public PasswordEncoder testPasswordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }
}
```

### Base test class

```java
@SpringBootTest(classes = BpmApplication.class)
@Transactional
@ActiveProfiles("bpm-test")
public abstract class BaseTest {

    @Autowired
    private WebApplicationContext context;
    @Autowired
    protected ObjectMapper objectMapper;

    protected MockMvc mockMvc;

    /** Replace the Feign client so tests do not need a service registry. */
    @MockitoBean
    protected UserDirectoryFeignClient userDirectoryFeignClient;

    @BeforeEach
    public void init() {
        UserSummary stub = new UserSummary(100L, "bpm-admin", "bpm-admin", null);
        when(userDirectoryFeignClient.getUser(anyLong())).thenReturn(stub);
        when(userDirectoryFeignClient.getUserByUsername(anyString())).thenReturn(stub);
        when(userDirectoryFeignClient.getBatch(any())).thenReturn(List.of(stub));

        mockMvc = MockMvcBuilders
                .webAppContextSetup(context)
                .apply(springSecurity())
                .build();
    }

    protected String formatJsonString(String jsonString) {
        JsonMapper jsonMapper = new JsonMapper();
        Object o = jsonMapper.readValue(jsonString, Object.class);
        return jsonMapper.writerWithDefaultPrettyPrinter().writeValueAsString(o);
    }

    protected RequestPostProcessor authUser() {
        List<SimpleGrantedAuthority> authorities = List.of(new SimpleGrantedAuthority("ROLE_ADMIN"));
        AuthUser authUser = new AuthUser(100L, "bpm-admin", null, authorities);
        return SecurityMockMvcRequestPostProcessors.authentication(
                new UsernamePasswordAuthenticationToken(authUser, null, authUser.getAuthorities()));
    }
}
```

### Example test

```java
@Test
void listStartable_Success() throws Exception {
    MvcResult result = mockMvc.perform(get("/api/runtime/process/startable")
                    .param("page", "1").param("size", "10")
                    .with(authUser()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data.list").isArray())
            .andReturn();
    System.out.println(formatJsonString(result.getResponse().getContentAsString()));
}
```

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
- [CONTRIBUTING.md](CONTRIBUTING.md) — contribution guide

## License

This project is dual-licensed:

- **Open Source License**: GNU Affero General Public License v3.0 (AGPL-3.0). You may use, modify and distribute this software under the terms of AGPL-3.0 for free.
- **Commercial License**: If you wish to use this software without the obligations of AGPL-3.0 (closed-source integration, proprietary SaaS, etc.), please contact us to obtain a commercial license.

See [`LICENSING.md`](LICENSING.md) and [`LICENSE.txt`](LICENSE.txt). Third-party dependencies (such as Flowable, Apache-2.0) are licensed under their own terms.
