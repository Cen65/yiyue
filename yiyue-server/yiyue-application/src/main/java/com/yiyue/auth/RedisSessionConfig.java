package com.yiyue.auth;

import org.springframework.context.annotation.*;
import org.springframework.session.data.redis.config.annotation.web.http.EnableRedisHttpSession;

@Configuration
@Profile("!test")
// 保留默认会话键，独立演示库通过配置隔离，防止重置后复用旧身份。
@EnableRedisHttpSession(
    redisNamespace = "${spring.session.redis.namespace}",
    maxInactiveIntervalInSeconds = 1800)
public class RedisSessionConfig {}
