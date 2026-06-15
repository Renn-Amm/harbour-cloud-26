package space.harbour.cloud.payments;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;

import java.time.Clock;

/**
 * Application-level Spring configuration.
 * {@code @EnableAsync} activates the {@code @Async} annotation used by
 * {@link BulkPaymentService#processAsync} to run background processing
 * on a managed thread pool.
 */
@Configuration
@EnableAsync
public class PaymentConfig {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
