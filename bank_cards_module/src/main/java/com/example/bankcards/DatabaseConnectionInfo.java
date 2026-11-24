package com.example.bankcards;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.Environment;
import org.springframework.core.env.PropertySource;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Arrays;


@Component
@RequiredArgsConstructor
public class DatabaseConnectionInfo implements ApplicationRunner {
    private final DataSource dataSource;
    private final Environment environment;
    private final ConfigurableEnvironment env;

    @Override
    public void run(ApplicationArguments args) throws Exception {
        try (Connection connection = dataSource.getConnection()) {
            DatabaseMetaData metadata = connection.getMetaData();

            System.out.println("========== DATABASE INFO ==========");
            System.out.println("Active profiles: " + Arrays.toString(environment.getActiveProfiles()));
            System.out.println("Datasource URL: " + environment.getProperty("spring.datasource.url"));
            System.out.println("URL: " + metadata.getURL());
            System.out.println("User: " + metadata.getUserName());

            try (Statement statement = connection.createStatement();
                 ResultSet resultSet = statement.executeQuery(
                         "SELECT current_database(), current_schema()")) {

                if (resultSet.next()) {
                    System.out.println("Database: " + resultSet.getString(1));
                    System.out.println("Schema: " + resultSet.getString(2));
                }
            }

            System.out.println("---- where does spring.datasource.url come from? ----");
            for (PropertySource<?> ps : env.getPropertySources()) {
                Object val = ps.getProperty("spring.datasource.url");
                if (val != null) {
                    System.out.println(ps.getName() + "  ->  " + val);
                }
            }

            System.out.println("SPRING_DATASOURCE_URL = " + System.getenv("SPRING_DATASOURCE_URL"));
            System.out.println("SPRING_APPLICATION_JSON = " + System.getenv("SPRING_APPLICATION_JSON"));
            System.out.println("SPRING_PROFILES_ACTIVE = " + System.getenv("SPRING_PROFILES_ACTIVE"));

            // 1) Полный список ВСЕХ property sources + попытка найти relaxed-формы
            for (PropertySource<?> ps : env.getPropertySources()) {
                System.out.println("SRC: " + ps.getName() + " [" + ps.getClass().getSimpleName() + "]");
                for (String key : new String[]{
                        "spring.datasource.url",
                        "SPRING_DATASOURCE_URL",
                        "spring.datasource.URL",
                        "spring_datasource_url"
                }) {
                    Object v = ps.getProperty(key);
                    if (v != null) System.out.println("   " + key + " -> " + v);
                }
            }

// 2) Все переменные окружения, содержащие datasource/spring
            System.getenv().forEach((k, v) -> {
                String lower = k.toLowerCase();
                if (lower.contains("datasource") || lower.contains("spring")) {
                    System.out.println("ENV " + k + " = " + v);
                }
            });

// 3) Все system properties, содержащие datasource/spring
            System.getProperties().forEach((k, v) -> {
                String ks = String.valueOf(k).toLowerCase();
                if (ks.contains("datasource") || ks.contains("spring")) {
                    System.out.println("SYS " + k + " = " + v);
                }
            });

            System.out.println("System.getProperty(\"spring.datasource.url\") = "
                    + System.getProperty("spring.datasource.url"));

            System.out.println("===================================");
        }
    }
}
