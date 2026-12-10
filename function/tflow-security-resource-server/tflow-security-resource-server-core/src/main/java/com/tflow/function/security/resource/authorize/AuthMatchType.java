package com.tflow.function.security.resource.authorize;

public enum AuthMatchType {
    /**
     * hasAnyAuthority：任意一个满足
     */
    ANY,
    /**
     * hasAllAuthority：全部必须满足
     */
    ALL
}