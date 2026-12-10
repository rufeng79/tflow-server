package com.tflow.app.auth.server.security.jackson;

import com.tflow.function.common.security.authentication.UsernameAuthentication;
import com.tflow.function.common.security.entity.AuthUser;
import org.springframework.security.core.GrantedAuthority;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.node.MissingNode;

import java.util.List;
import java.util.Set;

public class UsernameAuthenticationDeserializer extends ValueDeserializer<UsernameAuthentication> {

    private static final TypeReference<List<GrantedAuthority>> GRANTED_AUTHORITY_SET = new TypeReference<>() {
    };

    @Override
    public UsernameAuthentication deserialize(JsonParser jp, DeserializationContext ctxt) throws JacksonException {
        JsonNode jsonNode = ctxt.readTree(jp);

        // 读取 authUser 主体对象
        JsonNode authUserNode = readJsonNode(jsonNode, "authUser");
        AuthUser authUser = ctxt.readTreeAsValue(authUserNode, ctxt.getTypeFactory().constructType(AuthUser.class));

        // 读取 authorities（AbstractAuthenticationToken 里面的权限集合）
        JsonNode authoritiesNode = readJsonNode(jsonNode, "authorities");
        List<GrantedAuthority> authorities = ctxt.readTreeAsValue(authoritiesNode,
                ctxt.getTypeFactory().constructType(GRANTED_AUTHORITY_SET));

        // 构造 UsernameAuthentication
        UsernameAuthentication authentication = new UsernameAuthentication(authUser, authorities);
        // 你这个类构造器默认 setAuthenticated(true)，和你代码一致
        return authentication;
    }

    private JsonNode readJsonNode(JsonNode jsonNode, String field) {
        return jsonNode.has(field) ? jsonNode.get(field) : MissingNode.getInstance();
    }
}
