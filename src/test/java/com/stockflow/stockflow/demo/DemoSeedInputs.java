package com.stockflow.stockflow.demo;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.stream.IntStream;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;

/** DB에 접속하지 않고 사용자 전용 경로에 시연 계정과 MySQL 세션 입력 파일을 준비한다. */
public final class DemoSeedInputs {
    private static final SecureRandom RANDOM = new SecureRandom();

    private DemoSeedInputs() {}

    /** 계정 순서가 바뀌지 않도록 한 번 생성한 파일은 덮어쓰지 않는다. */
    public static void main(String[] args) throws IOException {
        Path directory = Path.of(System.getProperty("user.home"), ".stockflow", "demo88");
        Files.createDirectories(directory);
        if (directory.toRealPath().startsWith(Path.of("").toRealPath())) {
            throw new IOException("시연 로그인 정보는 저장소 밖에서만 관리합니다.");
        }
        if (Files.getFileStore(directory).supportsFileAttributeView("posix")) {
            Files.setPosixFilePermissions(directory, PosixFilePermissions.fromString("rwx------"));
        }
        Path addresses = directory.resolve("emails.txt");
        List<String> emails = Files.exists(addresses)
                ? Files.readAllLines(addresses)
                : IntStream.rangeClosed(1, 7).mapToObj(n -> "owner" + n + "@example.test").toList();
        write(directory, emails);
    }

    /** 이메일 순서대로 점주·점원 2명의 개별 암호를 만들고 해시만 SQL에 전달한다. */
    static void write(Path directory, List<String> emails) throws IOException {
        Path sql = directory.resolve("accounts.sql");
        Path logins = directory.resolve("logins.tsv");
        if (Files.exists(sql) || Files.exists(logins)) {
            throw new IOException("기존 accounts.sql과 logins.tsv를 사용하세요.");
        }
        if (emails.size() != 7 || emails.stream().map(s -> s.toLowerCase(Locale.ROOT)).distinct().count() != 7
                || emails.stream().anyMatch(s -> s.length() > 254
                || !s.matches("[A-Za-z0-9._+%-]+@[A-Za-z0-9.-]+[.][A-Za-z]{2,}"))) {
            throw new IOException("emails.txt에 서로 다른 테스트 주소 7개를 한 줄에 하나씩 지정하세요.");
        }

        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
        ArrayNode accounts = new JsonMapper().createArrayNode();
        StringBuilder rows = new StringBuilder();
        for (int i = 0; i < emails.size(); i++) {
            String email = emails.get(i);
            String viewId = "sf88view" + (i + 1);
            String receiptId = "sf88receipt" + (i + 1);
            String owner = password();
            String view = password();
            String receipt = password();
            accounts.addObject().put("email", email).put("owner_hash", encoder.encode(owner))
                    .put("view_id", viewId).put("view_hash", encoder.encode(view))
                    .put("receipt_id", receiptId).put("receipt_hash", encoder.encode(receipt));
            rows.append(String.join("\t", email, owner, viewId, view, receiptId, receipt)).append('\n');
        }
        Files.writeString(logins, rows, StandardOpenOption.CREATE_NEW);
        Files.writeString(sql, "SET @sf88_accounts = '" + accounts + "';\n", StandardOpenOption.CREATE_NEW);
    }

    /** 테스트 전용 임의 비밀번호를 만들며 콘솔에는 노출하지 않는다. */
    private static String password() {
        byte[] bytes = new byte[18];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
