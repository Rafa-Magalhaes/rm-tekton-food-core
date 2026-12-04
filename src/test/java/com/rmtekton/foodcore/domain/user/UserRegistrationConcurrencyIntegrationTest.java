package com.rmtekton.foodcore.domain.user;

import com.rmtekton.foodcore.domain.exception.ConflictException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class UserRegistrationConcurrencyIntegrationTest {

    @Autowired
    private UserService userService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final List<String> emailsToCleanup = new ArrayList<>();

    @AfterEach
    void tearDown() {
        for (String email : emailsToCleanup) {
            jdbcTemplate.update("DELETE FROM users WHERE email = ?", email);
        }
        emailsToCleanup.clear();
    }

    @Test
    @DisplayName("Deve permitir apenas 1 cadastro ativo e rejeitar 9 com ConflictException sob 10 threads simultâneas no PostgreSQL real")
    void shouldPreventDuplicateUserCreationUnderConcurrentRegistration() throws InterruptedException {
        int threadCount = 10;
        String email = registerEmailForCleanup("concurrency-" + UUID.randomUUID() + "@rmtekton.com");

        CountDownLatch readyLatch = new CountDownLatch(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(threadCount);

        AtomicInteger successCount = new AtomicInteger();
        AtomicInteger conflictCount = new AtomicInteger();
        AtomicInteger unexpectedErrorCount = new AtomicInteger();

        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        try {
            for (int i = 0; i < threadCount; i++) {
                final int index = i;
                executor.submit(() -> {
                    readyLatch.countDown();
                    try {
                        startLatch.await();
                        String emailVariant = (index % 2 == 0)
                                ? "  " + email.toUpperCase() + "  "
                                : email;
                        userService.register("Operador " + index, emailVariant, "SenhaConcorrente2026");
                        successCount.incrementAndGet();
                    } catch (ConflictException ex) {
                        conflictCount.incrementAndGet();
                    } catch (Throwable ex) {
                        unexpectedErrorCount.incrementAndGet();
                    } finally {
                        doneLatch.countDown();
                    }
                });
            }

            assertThat(readyLatch.await(10, TimeUnit.SECONDS)).isTrue();
            startLatch.countDown();
            assertThat(doneLatch.await(30, TimeUnit.SECONDS)).isTrue();
        } finally {
            executor.shutdownNow();
        }

        assertThat(unexpectedErrorCount.get()).isZero();
        assertThat(successCount.get()).isEqualTo(1);
        assertThat(conflictCount.get()).isEqualTo(threadCount - 1);
        assertThat(userRepository.existsByEmailAndActiveTrue(email)).isTrue();
    }

    @Test
    @DisplayName("Deve liberar reuso do e-mail após múltiplos Soft Deletes mantendo histórico e travando concorrência para contas ativas")
    void shouldAllowEmailReuseAfterSoftDeleteWhileEnforcingUniquenessForActiveUsers() throws InterruptedException {
        String email = registerEmailForCleanup("reuse-" + UUID.randomUUID() + "@rmtekton.com");

        // Ciclo 1: cadastra e desativa (Soft Delete)
        User firstAccount = userService.register("Operador Ciclo 1", email, "SenhaCiclo1");
        userService.deactivateAccount(firstAccount.getId());

        // Ciclo 2: recadastra com mesmo e-mail (em maiúsculas) e desativa novamente
        User secondAccount = userService.register("Operador Ciclo 2", "  " + email.toUpperCase() + "  ", "SenhaCiclo2");
        userService.deactivateAccount(secondAccount.getId());

        assertThat(secondAccount.getId()).isNotEqualTo(firstAccount.getId());
        assertThat(userRepository.existsByEmailAndActiveTrue(email)).isFalse();

        // Ciclo 3 sob concorrência real: 10 threads disputando o recadastro do e-mail liberado
        int threadCount = 10;
        CountDownLatch readyLatch = new CountDownLatch(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(threadCount);

        AtomicInteger successCount = new AtomicInteger();
        AtomicInteger conflictCount = new AtomicInteger();
        AtomicInteger unexpectedErrorCount = new AtomicInteger();

        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        try {
            for (int i = 0; i < threadCount; i++) {
                final int index = i;
                executor.submit(() -> {
                    readyLatch.countDown();
                    try {
                        startLatch.await();
                        userService.register("Operador Ciclo 3 - " + index, email, "SenhaCiclo3");
                        successCount.incrementAndGet();
                    } catch (ConflictException ex) {
                        conflictCount.incrementAndGet();
                    } catch (Throwable ex) {
                        unexpectedErrorCount.incrementAndGet();
                    } finally {
                        doneLatch.countDown();
                    }
                });
            }

            assertThat(readyLatch.await(10, TimeUnit.SECONDS)).isTrue();
            startLatch.countDown();
            assertThat(doneLatch.await(30, TimeUnit.SECONDS)).isTrue();
        } finally {
            executor.shutdownNow();
        }

        assertThat(unexpectedErrorCount.get()).isZero();
        assertThat(successCount.get()).isEqualTo(1);
        assertThat(conflictCount.get()).isEqualTo(threadCount - 1);

        Integer totalRows = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM users WHERE email = ?", Integer.class, email
        );
        Integer activeRows = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM users WHERE email = ? AND active = TRUE", Integer.class, email
        );

        assertThat(totalRows).isEqualTo(3);
        assertThat(activeRows).isEqualTo(1);
    }

    @Test
    @DisplayName("Deve garantir idempotência do bootstrap de ADMIN sob 5 réplicas concorrentes no PostgreSQL real")
    void shouldEnsureIdempotentAdminBootstrapUnderConcurrentStartups() throws InterruptedException {
        int replicaCount = 5;
        String adminEmail = registerEmailForCleanup("admin-bootstrap-" + UUID.randomUUID() + "@rmtekton.com");

        CountDownLatch readyLatch = new CountDownLatch(replicaCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(replicaCount);

        AtomicInteger createdCount = new AtomicInteger();
        AtomicInteger alreadyExistsCount = new AtomicInteger();
        AtomicInteger unexpectedErrorCount = new AtomicInteger();

        ExecutorService executor = Executors.newFixedThreadPool(replicaCount);
        try {
            for (int i = 0; i < replicaCount; i++) {
                executor.submit(() -> {
                    readyLatch.countDown();
                    try {
                        startLatch.await();
                        AdminBootstrapResult result = userService.ensureAdminExists(
                                "Admin Principal",
                                adminEmail,
                                "SenhaAdminConcorrente2026"
                        );
                        if (result == AdminBootstrapResult.CREATED) {
                            createdCount.incrementAndGet();
                        } else if (result == AdminBootstrapResult.ALREADY_EXISTS) {
                            alreadyExistsCount.incrementAndGet();
                        } else {
                            unexpectedErrorCount.incrementAndGet();
                        }
                    } catch (Throwable ex) {
                        unexpectedErrorCount.incrementAndGet();
                    } finally {
                        doneLatch.countDown();
                    }
                });
            }

            assertThat(readyLatch.await(10, TimeUnit.SECONDS)).isTrue();
            startLatch.countDown();
            assertThat(doneLatch.await(30, TimeUnit.SECONDS)).isTrue();
        } finally {
            executor.shutdownNow();
        }

        assertThat(unexpectedErrorCount.get()).isZero();
        assertThat(createdCount.get()).isEqualTo(1);
        assertThat(alreadyExistsCount.get()).isEqualTo(replicaCount - 1);
        assertThat(userRepository.findByEmailAndActiveTrue(adminEmail))
                .isPresent()
                .get()
                .extracting(User::getRole)
                .isEqualTo(UserRole.ADMIN);
    }

    private String registerEmailForCleanup(String email) {
        emailsToCleanup.add(email);
        return email;
    }
}