# 创建新应用

```bash
python3 generate_app.py user-center                        # revision=1.0.0-SNAPSHOT
python3 generate_app.py user-center --revision 2.3.4       # 指定版本
python3 generate_app.py user-center --revision 2.3.4  -o /path/to/out      # 指定路径
python3 generate_app.py user-center -r 2.3.4 --dry-run     # 预览
```

# 添加 client 步骤

1. 平台管理员添加 client（注意内部应用的回调地址是根据商户来的）
2. 生成应用
3. 平台管理员添加 Gateway 路由（内部应用才需要，外部应用不需要）
```yaml
    - id: demo5-center-server
      uri: lb://demo5-center-server
      predicates:
        - Path=/api/demo5-center-server/**,/external/demo5-center-server/**
      filters:
        - name: DomainTenant
```
4. 商户管理员导入 client 权限并赋予角色权限
5. 应用修改配置，启动（内部应用还需要将 server 的 Maven 依赖改为 internal resource server）

# 注意

1. 本地环境注意域名代理和 JDK 证书的问题
2. 内部应用的 API 要走网关