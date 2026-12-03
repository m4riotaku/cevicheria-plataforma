package com.cevicheria.platform.config;

import com.zaxxer.hikari.HikariDataSource;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * MariaDB/MySQL usan REPEATABLE READ por defecto: después del primer SELECT, una transacción
 * sigue leyendo la "foto" inicial aunque luego bloquee la fila. Así, dos cobros simultáneos
 * sobre el mismo pago veían S/ 0 aplicados y ambos pasaban. Con READ COMMITTED, cada consulta
 * posterior al bloqueo lee lo último confirmado y los controles de saldo y stock funcionan.
 * Se fija en código para que no dependa del application.yaml de cada servidor.
 */
@Configuration
public class TransactionIsolationConfig {

    @Bean
    public static BeanPostProcessor readCommittedDataSource() {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessBeforeInitialization(Object bean, String beanName) {
                if (bean instanceof HikariDataSource ds) {
                    ds.setTransactionIsolation("TRANSACTION_READ_COMMITTED");
                }
                return bean;
            }
        };
    }
}
