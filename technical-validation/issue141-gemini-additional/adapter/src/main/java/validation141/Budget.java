package validation141;

import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import static validation141.Support.*;

/** 영속 예약을 전송보다 먼저 기록한다. 실패·프로세스 종료에도 예약을 돌려주지 않는다. */
final class Budget {
    interface Guard {
        void check(int alreadyUsed, long inputBytes);
        // 잠금 안에서 이미 읽고 검증한 원장만 전달한다. 같은 파일을 다시 열지 않는다.
        default void check(int alreadyUsed,long inputBytes,List<String> ledger) { check(alreadyUsed,inputBytes); }
    }
    private final Path file;
    private final Guard guard;
    private final int runLimit;
    private int reservedThisRun;
    Budget(Path file, Guard guard) { this(file,guard,30); }
    Budget(Path file,Guard guard,int runLimit) {
        require(runLimit>0 && runLimit<=30,"INVALID_RUN_LIMIT");
        this.file=file; this.guard=guard; this.runLimit=runLimit;
    }
    int reserve(long inputBytes) {
        synchronized (Budget.class) {
            try {
                Files.createDirectories(file.getParent());
                try (FileChannel channel = FileChannel.open(file, StandardOpenOption.CREATE, StandardOpenOption.READ, StandardOpenOption.WRITE);
                     var lock = channel.lock()) {
                    require(channel.size() <= 32768, "INVALID_LEDGER");
                    ByteBuffer buffer = ByteBuffer.allocate((int)channel.size());
                    while (buffer.hasRemaining()) require(channel.read(buffer) > 0, "INVALID_LEDGER");
                    String raw = new String(buffer.array(), StandardCharsets.UTF_8);
                    List<String> lines = raw.isEmpty() ? List.of() : raw.lines().toList();
                    require(raw.isEmpty() || raw.endsWith("\n"), "INVALID_LEDGER");
                    for (int i=0;i<lines.size();i++) {
                        var entry=JSON.readTree(lines.get(i));
                        keys(entry,Set.of("attempt","at"));
                        require(number(entry,"attempt")==i+1, "INVALID_LEDGER");
                        Instant.parse(text(entry,"at"));
                    }
                    require(lines.size()<30, "CALL_LIMIT_30");
                    require(reservedThisRun<runLimit,"RUN_CALL_LIMIT");
                    guard.check(lines.size(), inputBytes, lines);
                    int attempt=lines.size()+1;
                    byte[] bytes=(JSON.writeValueAsString(Map.of("attempt",attempt,"at",Instant.now().toString()))+"\n").getBytes(StandardCharsets.UTF_8);
                    channel.position(channel.size());
                    ByteBuffer pending=ByteBuffer.wrap(bytes);
                    while(pending.hasRemaining()) channel.write(pending);
                    channel.force(true);
                    reservedThisRun++;
                    return attempt;
                }
            } catch (Blocked error) { throw error; }
            catch (Exception error) { throw new Blocked("LEDGER_UNAVAILABLE",error); }
        }
    }
    int used() {
        try { return Files.exists(file) ? (int)Files.readString(file).lines().count() : 0; }
        catch(Exception ignored) { throw new Blocked("LEDGER_UNAVAILABLE"); }
    }
}
