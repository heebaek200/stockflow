package com.stockflow.stockflow.recommendation.service;

import jakarta.annotation.PostConstruct;
import java.io.IOException;
import java.time.LocalDate;
import java.util.Properties;
import java.util.stream.Collectors;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;
import java.util.Arrays;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/** 실행 환경에 따라 발주 추천 필수 설정을 검증한다. */
@Component
@RequiredArgsConstructor
class RecommendationSettingsValidator {

    // 공휴일 설정 없이 실행할 수 있는 개발·테스트 환경이다.
    private static final Set<String> OPTIONAL_PROFILES =
            Set.of("local", "ci");

    private final RecommendationSettings settings;
    private final Environment environment;

    /** 애플리케이션 기동 시 공휴일 설정 누락 여부를 검사한다. */
    @PostConstruct
    void validate() {

        // 현재 활성화된 Spring 프로파일을 모두 조회한다.
        String[] profiles = environment.getActiveProfiles();

        // 활성 프로파일이 모두 local 또는 ci인 경우에만
        // 공휴일 목록이 비어 있는 상태를 허용한다.
        boolean optional = profiles.length > 0
                && Arrays.stream(profiles)
                .allMatch(OPTIONAL_PROFILES::contains);

        // 운영 환경에서 공휴일을 평일이나 주말로 잘못 계산하는 것을 방지한다.
        // 프로파일 미지정 및 운영 프로파일 혼용도 함께 차단한다.
        if (!optional && settings.publicHolidays().isEmpty()) {
            throw new IllegalStateException(
                    "발주 추천에 필요한 한국 공휴일 설정이 없습니다. "
                            + "stockflow.recommendation.public-holidays를 설정해 주세요.");
        }

        // 로컬·테스트 환경에서는 공휴일 미설정을 허용한다.
        if (settings.publicHolidays().isEmpty()) {
            return;
        }

        // 서버 설정과 공개 캘린더 원본을 날짜 단위로 비교한다.
        try {
            ClassPathResource resource = new ClassPathResource(
                    "recommendation/kr-holidays-2025-2027.properties");

            Properties properties =
                    PropertiesLoaderUtils.loadProperties(resource);

            String holidays = properties.getProperty(
                    "stockflow.recommendation.public-holidays");

            if (holidays == null || holidays.isBlank()) {
                throw new IllegalStateException(
                        "공휴일 기준 자료가 비어 있습니다.");
            }

            // 기준 자료를 날짜 집합으로 변환한다.
            Set<LocalDate> missing = Arrays.stream(holidays.split(","))
                    .map(String::trim)
                    .map(LocalDate::parse)
                    .collect(Collectors.toSet());

            // 서버에 등록된 날짜를 제거하면 누락된 날짜만 남는다.
            missing.removeAll(settings.publicHolidays());

            if (!missing.isEmpty()) {
                throw new IllegalStateException(
                        "누락된 한국 공휴일이 있습니다. " + missing);
            }

        } catch (IOException exception) {
            throw new IllegalStateException(
                    "공휴일 기준 자료를 읽을 수 없습니다.",
                    exception);
        }
    }
}