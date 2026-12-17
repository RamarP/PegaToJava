package com.example.cases;

import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.session.jdbc.config.annotation.web.http.EnableJdbcHttpSession;

@Configuration
@Profile("cluster")
@EnableJdbcHttpSession(maxInactiveIntervalInSeconds = 1800)
class ClusterSessionConfiguration {}
