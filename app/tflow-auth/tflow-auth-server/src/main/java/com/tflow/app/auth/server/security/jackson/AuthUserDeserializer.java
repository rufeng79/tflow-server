package com.tflow.app.auth.server.security.jackson;

import com.tflow.function.common.security.entity.AuthUser;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.GrantedAuthority;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.node.MissingNode;

import java.util.Set;

@Slf4j
public class AuthUserDeserializer extends ValueDeserializer<AuthUser> {

    private static final TypeReference<Set<GrantedAuthority>> GRANTED_AUTHORITY_SET = new TypeReference<>() {
    };

    private static final TypeReference<Set<String>> STRING_SET = new TypeReference<>() {
    };


    @Override
    public AuthUser deserialize(JsonParser jp, DeserializationContext ctxt) throws JacksonException {
        JsonNode jsonNode = ctxt.readTree(jp);
        JsonNode authoritiesNode = readJsonNode(jsonNode, "authorities");
        Set<GrantedAuthority> authorities = ctxt.readTreeAsValue(authoritiesNode,
                ctxt.getTypeFactory().constructType(GRANTED_AUTHORITY_SET));
        JsonNode passwordNode = readJsonNode(jsonNode, "password");

        Long userId = readJsonNode(jsonNode, "userId").asLong();
        Long tenantId = readJsonNode(jsonNode, "tenantId").asLong();
        Long companyId = readJsonNode(jsonNode, "companyId").isMissingNode()
                ? null : readJsonNode(jsonNode, "companyId").asLong();
        Long subsidiaryId = readJsonNode(jsonNode, "subsidiaryId").isMissingNode()
                ? null : readJsonNode(jsonNode, "subsidiaryId").asLong();
        Long deptId = readJsonNode(jsonNode, "deptId").isMissingNode()
                ? null : readJsonNode(jsonNode, "deptId").asLong();
        Long topDeptId = readJsonNode(jsonNode, "topDeptId").isMissingNode()
                || readJsonNode(jsonNode, "topDeptId").isNull()
                ? null : readJsonNode(jsonNode, "topDeptId").asLong();
        Long currentPostId = readJsonNode(jsonNode, "currentPostId").isMissingNode()
                || readJsonNode(jsonNode, "currentPostId").isNull()
                ? null : readJsonNode(jsonNode, "currentPostId").asLong();
        Long positionId = readJsonNode(jsonNode, "positionId").isMissingNode()
                || readJsonNode(jsonNode, "positionId").isNull()
                ? null : readJsonNode(jsonNode, "positionId").asLong();
        Integer positionLevel = readJsonNode(jsonNode, "positionLevel").isMissingNode()
                || readJsonNode(jsonNode, "positionLevel").isNull()
                ? null : readJsonNode(jsonNode, "positionLevel").asInt();
        String username = readJsonNode(jsonNode, "username").asString();
        String password = (passwordNode.isMissingNode()) ? null : passwordNode.stringValue();

        boolean enabled = readJsonNode(jsonNode, "enabled").asBoolean();
        boolean accountNonExpired = readJsonNode(jsonNode, "accountNonExpired").asBoolean();
        boolean credentialsNonExpired = readJsonNode(jsonNode, "credentialsNonExpired").asBoolean();
        boolean accountNonLocked = readJsonNode(jsonNode, "accountNonLocked").asBoolean();

        AuthUser result = new AuthUser(tenantId, userId, username, password, authorities,
                companyId, subsidiaryId, deptId);
        result.setTopDeptId(topDeptId);
        result.setCurrentPostId(currentPostId);
        result.setPositionId(positionId);
        result.setPositionLevel(positionLevel);

        JsonNode postRoleCodes = readJsonNode(jsonNode, "postRoleCodes");
        JsonNode userRoleCodes = readJsonNode(jsonNode, "userRoleCodes");

        // 会话里可能是旧数据（没有这些字段）—— 缺失时按空集合处理，别把登录搞挂
        result.setPostRoleCodes(ctxt.readTreeAsValue(postRoleCodes, ctxt.getTypeFactory().constructType(STRING_SET)));
        result.setUserRoleCodes(ctxt.readTreeAsValue(userRoleCodes, ctxt.getTypeFactory().constructType(STRING_SET)));
        if (passwordNode.asString(null) == null) {
            result.eraseCredentials();
        }
        return result;
    }

    private JsonNode readJsonNode(JsonNode jsonNode, String field) {
        return jsonNode.has(field) ? jsonNode.get(field) : MissingNode.getInstance();
    }

}