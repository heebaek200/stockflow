-- #200. A의 시연 Redis에서만 실행한다. 인수는 check|clear, 확인한 run_id, 논리 DB 번호다.
-- SCAN 중에도 키나 인증 값은 클라이언트에 반환하지 않는다.
local mode, expected, db = ARGV[1], ARGV[2], ARGV[3]
local actual = redis.call('INFO', 'server'):match('run_id:(%x+)')
if #ARGV ~= 3 or (mode ~= 'check' and mode ~= 'clear') or not actual or actual ~= expected or db ~= '0' then
    return redis.error_reply('Check the demo Redis instance, database and mode')
end
redis.call('SELECT', 0)

-- 이메일 재발송 제한은 만료 시각까지 그대로 둔다.
local function disposable(key)
    if key:match('^stockflow:verify:.*:cooldown$') then return false end
    return key:match('^stockflow:login:') or key:match('^stockflow:social:')
        or key:match('^stockflow:verify:.*:challenge$')
        or key:match('^stockflow:verify:.*:proof:.*$')
end

-- 두 백엔드가 멈춘 시연 환경에서만 전체 순회를 수행한다.
local function scan(remove)
    local cursor, count = '0', 0
    repeat
        local result = redis.call('SCAN', cursor, 'MATCH', 'stockflow:*', 'COUNT', 200)
        cursor = result[1]
        for _, key in ipairs(result[2]) do
            if disposable(key) then
                if remove then redis.call('UNLINK', key) end
                count = count + 1
            end
        end
    until cursor == '0'
    return count
end

if mode == 'clear' then scan(true) end
return scan(false)
