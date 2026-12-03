package com.lazy.examsystem.runtime.config;

import java.util.Properties;
import org.apache.ibatis.mapping.DatabaseIdProvider;
import org.apache.ibatis.mapping.VendorDatabaseIdProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 选择与当前数据源相符的数据库方言配置。 */
@Configuration
public class DatabaseDialectConfig {
  @Bean
  DatabaseIdProvider databaseIdProvider() {
    var provider = new VendorDatabaseIdProvider();
    var names = new Properties();
    names.setProperty("MySQL", "mysql");
    provider.setProperties(names);
    return provider;
  }
}
