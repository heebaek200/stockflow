package com.stockflow.stockflow.recommendation.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;

/** 공휴일 목록이 비어 있을 때 프로파일별 실제 기동 결과를 확인한다. */
class RecommendationSettingsValidatorTest {
    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(RecommendationSettings.class)
    @Import(RecommendationSettingsValidator.class)
    static class Config {}

    private ApplicationContextRunner context(String profiles) {
        // CI 프로파일이 테스트 프로세스에서 유입되지 않도록 빈 문자열도 직접 지정한다.
        return new ApplicationContextRunner().withUserConfiguration(Config.class)
                .withPropertyValues("spring.profiles.active=" + profiles);
    }

    @ParameterizedTest
    @ValueSource(strings = {"local", "ci", "local,ci"})
    void permitsMissingHolidaysInLocalAndCi(String profiles) {
        context(profiles).run(application -> assertThat(application).hasNotFailed());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "dev", "demo", "prod", "local,prod", "ci,dev"})
    void failsStartupWithoutHolidaysOutsideLocalAndCi(String profiles) {
        context(profiles).run(application -> {
            assertThat(application).hasFailed();
            assertThat(application.getStartupFailure()).hasRootCauseInstanceOf(IllegalStateException.class)
                    .rootCause().hasMessageContaining("stockflow.recommendation.public-holidays");
        });
    }

    /** 두 공개 자료를 대조한 날짜를 사용한다. CI에서 외부 네트워크를 호출하지 않는다. */
    @Test
    void bindsPublishedHolidayDatesIncludingTemporaryAndSubstituteHolidays() throws IOException {
        context("prod").withPropertyValues(holidayProperty()).run(application -> {
            assertThat(application).hasNotFailed();
            Set<LocalDate> dates = application.getBean(RecommendationSettings.class).publicHolidays();
            assertThat(dates).hasSize(65).contains(LocalDate.of(2025, 1, 27),
                    LocalDate.of(2026, 3, 2), LocalDate.of(2027, 2, 9));
            // 각 연도 날짜를 정렬해 비교하므로 수가 같아도 날짜가 달라지면 실패한다.
            assertThat(fingerprint(dates, 2025)).isEqualTo("7C5BC4B3A59A644539909607259812105140C4C6236940C201637B8DE6661150");
            assertThat(fingerprint(dates, 2026)).isEqualTo("4C75DE8AD2BC854ED787456AD0CE837A05B7753010B0C88508EC3B868E8D5DA2");
            assertThat(fingerprint(dates, 2027)).isEqualTo("C409A34AB15351E2F04B1932E15CC2D363F302B9C25E334338EBD737826F8935");
        });
    }

    /** 운영 설정에서 한 날짜를 빼거나 다른 날짜로 바꿔도 기동 단계에서 누락 날짜를 알려야 한다. */
    @ParameterizedTest
    @ValueSource(strings = {"", "2026-03-03,"})
    void rejectsMissingOrReplacedHolidayOnStartup(String replacement) throws IOException {
        String edited = holidayProperty().replace("2026-03-02,", replacement);
        context("prod").withPropertyValues(edited).run(application -> {
            assertThat(application).hasFailed();
            assertThat(application.getStartupFailure()).hasRootCauseInstanceOf(IllegalStateException.class)
                    .rootCause().hasMessageContaining("2026-03-02");
        });
    }

    /** 테스트 사본이 메인 리소스를 가려 잘못된 배포 파일이 통과하지 않도록 한다. */
    @Test
    void loadsOnlyOneCalendarOnTheClasspath() throws IOException {
        assertThat(java.util.Collections.list(getClass().getClassLoader()
                .getResources("recommendation/kr-holidays-2025-2027.properties"))).hasSize(1);
    }

    /** 기준 자료 자체의 누락과 날짜 교체를 구분한다. 서버 기동 검증과 별개의 자료 검사다. */
    @Test
    void detectsMissingOrReplacedDatesInTheFixture() throws IOException {
        context("prod").withPropertyValues(holidayProperty()).run(application -> {
            Set<LocalDate> baseline = application.getBean(RecommendationSettings.class).publicHolidays();
            Set<LocalDate> edited = new HashSet<>(baseline);
            String expected = fingerprint(baseline, 2026);
            assertThat(edited.remove(LocalDate.of(2026, 3, 2))).isTrue();
            assertThat(fingerprint(edited, 2026)).isNotEqualTo(expected);
            edited.add(LocalDate.of(2026, 3, 3));
            assertThat(edited).hasSameSizeAs(baseline);
            assertThat(fingerprint(edited, 2026)).isNotEqualTo(expected);
        });
    }

    private String holidayProperty() throws IOException {
        String key = "stockflow.recommendation.public-holidays";
        ClassPathResource resource = new ClassPathResource("recommendation/kr-holidays-2025-2027.properties");
        return key + "=" + PropertiesLoaderUtils.loadProperties(resource).getProperty(key);
    }

    private String fingerprint(Set<LocalDate> days, int year) throws NoSuchAlgorithmException {
        String values = days.stream().filter(day -> day.getYear() == year)
                .sorted().map(LocalDate::toString).collect(Collectors.joining(","));
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(values.getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().withUpperCase().formatHex(digest);
    }
}
