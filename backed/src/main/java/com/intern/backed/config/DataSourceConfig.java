package com.intern.backed.config;

import com.zaxxer.hikari.HikariDataSource;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.jdbc.DataSourceProperties;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;

/**
 * 双数据源：MySQL 存业务数据（主），PostgreSQL/pgvector 只供向量表检索。
 * 关键字通道用的是 PG 语法（metadata->>'kb_id'、ILIKE），必须走 PG 连接，
 * 否则会在 MySQL 上报 BadSqlGrammarException。
 */
@Configuration
public class DataSourceConfig {

    @Bean
    @Primary
    @ConfigurationProperties("spring.datasource")
    public DataSourceProperties mysqlDataSourceProperties() {
        return new DataSourceProperties();
    }

    /** 走 DataSourceProperties 才能把 spring.datasource.url 正确映射成 Hikari 的 jdbcUrl */
    @Bean
    @Primary
    public DataSource mysqlDataSource(
            @Qualifier("mysqlDataSourceProperties") DataSourceProperties properties) {
        return properties.initializeDataSourceBuilder().build();
    }

    @Bean("pgVectorDataSource")
    public DataSource pgVectorDataSource(
            @Value("${rag.pgvector.host}") String host,
            @Value("${rag.pgvector.port}") int port,
            @Value("${rag.pgvector.database}") String database,
            @Value("${rag.pgvector.user}") String user,
            @Value("${rag.pgvector.password}") String password) {
        HikariDataSource ds = new HikariDataSource();
        ds.setDriverClassName("org.postgresql.Driver");
        ds.setJdbcUrl("jdbc:postgresql://" + host + ":" + port + "/" + database);
        ds.setUsername(user);
        ds.setPassword(password);
        ds.setMaximumPoolSize(5);
        ds.setPoolName("pgvector-pool");
        return ds;
    }

    @Bean("pgVectorJdbcTemplate")
    public JdbcTemplate pgVectorJdbcTemplate(@Qualifier("pgVectorDataSource") DataSource dataSource) {
        return new JdbcTemplate(dataSource);
    }

    /**
     * 必须显式声明：容器里一旦存在任何 JdbcOperations bean，
     * Boot 的 JdbcTemplateAutoConfiguration 就会退避，业务侧注入将拿不到 MySQL 模板。
     */
    @Bean
    @Primary
    public JdbcTemplate mysqlJdbcTemplate(@Qualifier("mysqlDataSource") DataSource dataSource) {
        return new JdbcTemplate(dataSource);
    }
}