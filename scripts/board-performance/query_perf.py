"""점주 게시판 기준 성능 측정. 앱·쿼리·인덱스를 변경하지 않는다."""
from __future__ import annotations
import argparse, csv, hashlib, json, math, os, platform, random, re, statistics, subprocess, sys, time, zipfile
from datetime import datetime, timedelta
from pathlib import Path
import bcrypt, pymysql, requests

ROOT = Path(__file__).resolve().parents[2]
DB = "stockflow_board_perf"
SEED = 167
START = datetime(2026, 12, 1)
EXPECTED = {"all":270000, "kim":27000, "lee":540, "contains":54000, "prefix":27000}
CASES = [(name, page) for name, pages in [("all",[0,1000]),("kim",[0,1000]),("lee",[0,20]),("contains",[0,1000]),("prefix",[0,1000])] for page in pages]
API = "http://127.0.0.1:18077"
FIELDS = {"id","authorName","mine","createdAt","category","title"}

def dump(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, ensure_ascii=False, indent=2, default=str)+"\n", encoding="utf-8")

def connect():
    # 의도하지 않은 공용 DB 접속을 막기 위해 주소·포트·스키마를 고정한다.
    return pymysql.connect(host="127.0.0.1", port=33375, user="root",
        password=os.environ["BOARD_PERF_DB_PASSWORD"], database=DB,
        charset="utf8mb4", autocommit=True, cursorclass=pymysql.cursors.DictCursor)

def query(c, sql, params=None):
    with c.cursor() as cur:
        cur.execute(sql, params)
        return cur.fetchall()

def scalar(c, sql):
    return next(iter(query(c, sql)[0].values()))

def init_schema():
    with connect() as c:
        if scalar(c,"SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE()"):
            raise RuntimeError("초기화 중단: 전용 DB가 비어 있지 않습니다. 기존 데이터는 덮어쓰지 않습니다.")
        for statement in (ROOT/"src/main/resources/db/schema.sql").read_text(encoding="utf-8-sig").split(";"):
            if statement.strip(): query(c, statement)
    print("초기 스키마 적용 완료", flush=True)

def seed():
    with connect() as c:
        if scalar(c,"SELECT COUNT(*) FROM owner") or scalar(c,"SELECT COUNT(*) FROM owner_post"):
            raise RuntimeError("적재 중단: 데이터가 있습니다. 동일 데이터 재측정에는 seed를 반복하지 않습니다.")
        password_hash = bcrypt.hashpw(os.environ["BOARD_PERF_OWNER_PASSWORD"].encode(), bcrypt.gensalt(rounds=12)).decode()
        owners=[]
        for owner in range(1,902):
            name = "김하늘" if owner==1 else "이서준" if owner in (2,3) else f"가상점주{owner:04d}"
            owners.append((owner, f"performance{owner:06d}@example.test", name, password_hash, START, START))
        with c.cursor() as cur:
            cur.executemany("INSERT INTO owner(id,email,signup_method,display_name,password_hash,created_at,updated_at) VALUES (%s,%s,'EMAIL',%s,%s,%s,%s)",owners)
        posts=[]
        for owner in range(1,902):
            for number in range(30000 if owner==1 else 300):
                within=number%100
                group="prefix" if within<10 else "middle" if within<20 else "none"
                deleted=within in (0,10) or 20<=within<28
                title = f"교대 운영 기록 {owner:04d}-{number:05d}" if group=="prefix" else f"운영 교대 기록 {owner:04d}-{number:05d}" if group=="middle" else f"운영 기록 {owner:04d}-{number:05d}"
                posts.append((owner,("QUESTION","INFO","FREE")[number%3],title,deleted))
        random.Random(SEED).shuffle(posts)
        digest=hashlib.sha256()
        # 5건 단위로 같은 시각. 본문은 고정 일반 텍스트 200자.
        body=("성능 검증 가상 게시글입니다. "*20)[:200]
        sql="INSERT INTO owner_post(id,owner_id,category,title,content,created_at,updated_at,deleted_at) VALUES (%s,%s,%s,%s,%s,%s,%s,%s)"
        with c.cursor() as cur:
            for start in range(0,len(posts),5000):
                rows=[]
                for index,(owner,category,title,deleted) in enumerate(posts[start:start+5000],start):
                    created=START+timedelta(seconds=index//5)
                    row=(index+1,owner,category,title,body,created,created,created+timedelta(days=1) if deleted else None)
                    digest.update(json.dumps(row,ensure_ascii=False,default=str,separators=(",",":")).encode())
                    rows.append(row)
                cur.executemany(sql,rows)
                print(f"적재 {start+len(rows)}/300000",flush=True)
        return {"seed":SEED,"posts_sha256":digest.hexdigest(),"shuffle":"Python random.Random(167).shuffle, 전체 글 순열",
            "time":"2026-12-01T00:00:00 UTC부터 순열 5건마다 1초 증가","body_length":len(body),"python":platform.python_version()}

def verify(c, out):
    total=query(c,"SELECT COUNT(*) total, SUM(deleted_at IS NULL) active, SUM(deleted_at IS NOT NULL) deleted FROM owner_post")[0]
    assert {k:int(v) for k,v in total.items()}=={"total":300000,"active":270000,"deleted":30000},total
    assert scalar(c,"SELECT COUNT(*) FROM owner")==901
    authors=query(c,"""SELECT o.id,o.display_name,COUNT(p.id) total,SUM(p.deleted_at IS NULL) active,SUM(p.deleted_at IS NOT NULL) deleted
        FROM owner o JOIN owner_post p ON p.owner_id=o.id GROUP BY o.id,o.display_name ORDER BY o.id""")
    assert len(authors)==901
    for row in authors:
        expected=30000 if row["id"]==1 else 300
        assert (int(row["total"]),int(row["active"]),int(row["deleted"]))==(expected,expected*9//10,expected//10),row
    names=query(c,"SELECT display_name,COUNT(*) people FROM owner GROUP BY display_name HAVING COUNT(*)>1")
    assert names==[{"display_name":"이서준","people":2}],names
    groups=query(c,"""SELECT CASE WHEN title LIKE '교대%' THEN 'prefix' WHEN title LIKE '%교대%' THEN 'middle' ELSE 'none' END title_group,
        COUNT(*) total,SUM(deleted_at IS NULL) active,SUM(deleted_at IS NOT NULL) deleted FROM owner_post GROUP BY title_group ORDER BY title_group""")
    assert {r["title_group"]:(int(r["total"]),int(r["active"]),int(r["deleted"])) for r in groups}=={
        "prefix":(30000,27000,3000),"middle":(30000,27000,3000),"none":(240000,216000,24000)},groups
    per_author_groups=query(c,"""SELECT owner_id,
        CASE WHEN title LIKE '교대%' THEN 'prefix' WHEN title LIKE '%교대%' THEN 'middle' ELSE 'none' END title_group,
        COUNT(*) total,SUM(deleted_at IS NULL) active,SUM(deleted_at IS NOT NULL) deleted
        FROM owner_post GROUP BY owner_id,title_group ORDER BY owner_id,title_group""")
    for r in per_author_groups:
        scale=300 if r["owner_id"]==1 else 3
        multiplier=80 if r["title_group"]=="none" else 10
        expected=scale*multiplier
        assert (int(r["total"]),int(r["active"]),int(r["deleted"]))==(expected,expected*9//10,expected//10),r
    ties=query(c,"SELECT COUNT(*) groups_count,MIN(n) min_group,MAX(n) max_group FROM (SELECT created_at,COUNT(*) n FROM owner_post GROUP BY created_at) t")[0]
    assert ties=={"groups_count":60000,"min_group":5,"max_group":5},ties
    checks={"totals":total,"authors":authors,"duplicate_names":names,"title_groups":groups,"per_author_title_groups":per_author_groups,"timestamp_ties":ties}
    dump(out/"verification.json",checks)
    return checks

def cmd(*args):
    return subprocess.check_output(args,cwd=ROOT,text=True,encoding="utf-8",errors="replace").strip()

def snapshot(c,out):
    hashes={str(p.relative_to(ROOT)):hashlib.sha256(p.read_bytes()).hexdigest()
        for p in sorted((ROOT/"src").rglob("*")) if p.is_file()}
    dump(out/"source-sha256.json",hashes)
    dirty=cmd("git","ls-files","--modified","--others","--exclude-standard","--","src").splitlines()
    with zipfile.ZipFile(out/"source-working-tree-files.zip","w",zipfile.ZIP_DEFLATED) as archive:
        for relative in dirty:
            path=ROOT/relative
            if path.is_file(): archive.write(path,relative)
    dump(out/"script-sha256.json",{str(p.relative_to(ROOT)):hashlib.sha256(p.read_bytes()).hexdigest()
        for p in sorted((ROOT/"scripts/board-performance").rglob("*")) if p.is_file() and "__pycache__" not in p.parts})
    (out/"source-working-tree.patch").write_text(cmd("git","diff","--","src"),encoding="utf-8")
    index={table:query(c,f"SHOW INDEX FROM {table}") for table in ("owner","owner_post","owner_post_comment")}
    dump(out/"indexes.json",index)
    dump(out/"table-definitions.json",{table:query(c,f"SHOW CREATE TABLE {table}") for table in index})
    with c.cursor() as cur:
        cur.execute("SHOW GLOBAL VARIABLES")
        variables={r["Variable_name"]:r["Value"] for r in cur.fetchall()}
    # 파라미터·호스트 경로 등 비밀값 없는 성능 관련 설정만 보존.
    selected={k:v for k,v in variables.items() if k in (
        "version","version_compile_machine","version_compile_os","character_set_server","collation_server",
        "innodb_buffer_pool_size","innodb_flush_log_at_trx_commit","innodb_flush_method","innodb_io_capacity",
        "innodb_log_buffer_size","innodb_redo_log_capacity","innodb_stats_persistent","innodb_stats_persistent_sample_pages",
        "max_connections","max_allowed_packet","performance_schema","transaction_isolation","time_zone","system_time_zone",
        "general_log","log_output","optimizer_switch","sort_buffer_size","join_buffer_size","tmp_table_size","max_heap_table_size")}
    inspect=json.loads(cmd("docker","inspect","stockflow-board-perf-mysql"))[0]
    resources={k:inspect["HostConfig"].get(k) for k in ("NanoCpus","Memory","MemorySwap","CpuQuota","CpuPeriod","CpusetCpus")}
    env={"utc":datetime.utcnow().isoformat()+"Z","git_head":cmd("git","rev-parse","HEAD"),
        "git_branch":cmd("git","branch","--show-current"),"git_status":cmd("git","status","--short"),
        "jar_sha256":hashlib.sha256((ROOT/"build/libs/board-query-utc.jar").read_bytes()).hexdigest(),
        "python":sys.version,"platform":platform.platform(),"java":subprocess.run(["java","-version"],capture_output=True,text=True).stderr,
        "db":selected,"mysql_image_id":inspect["Image"],"mysql_resources":resources,
        "docker_resources":json.loads(cmd("docker","info","--format",'{"cpus":{{.NCPU}},"memory":{{.MemTotal}},"os":"{{.OperatingSystem}}"}')),
        "request_account":{"owner_id":901,"display_name":"가상점주0901","role":"OWNER","store_count":0,"entitlement_count":0},
        "app":{"url":API,"profile":"dev","ddl_auto":"validate","heap":"-Xms512m -Xmx1g","ActiveProcessorCount":2,
            "sql_logging":"OFF","writes_during_measurement":False},
        "method":{"warmup":5,"measure":30,"order":"단일 클라이언트 순차","p95":"nearest rank: 정렬 후 ceil(0.95*n)번째",
            "sql_timer":"perf_counter_ns: execute 직전부터 fetchall 완료까지","api_timer":"perf_counter_ns: HTTP GET 직전부터 본문 수신 완료까지",
            "plans_excluded":True,"general_log_during_measurement":False,"rows":"performance_schema ROWS_EXAMINED, 계획 각 노드 rows·loops 별도 보존",
            "session":"연결 재사용, PyMySQL autocommit, requests.Session HTTP keep-alive"}}
    dump(out/"environment.json",env)
    return hashes,index

def params_for(name,page):
    p={"page":page,"size":20}
    if name=="kim": p["authorName"]="김하늘"
    if name=="lee": p["authorName"]="이서준"
    if name=="contains": p["title"]="교대"
    return p

def login(session):
    response=session.post(API+"/api/auth/owners/login",json={"email":"performance000901@example.test","password":os.environ["BOARD_PERF_OWNER_PASSWORD"]},timeout=60)
    response.raise_for_status()
    session.headers["Authorization"]="Bearer "+response.json()["data"]["accessToken"]

def fetch_api(session,params):
    response=session.get(API+"/api/owner-posts",params=params,timeout=120)
    elapsed=None
    if response.status_code!=200: raise RuntimeError(f"API 측정 실패: HTTP {response.status_code}, {response.text[:200]}")
    return response

def capture(c,session,name,page,out):
    params=params_for(name,page)
    query(c,"SET GLOBAL general_log=OFF")
    query(c,"SET GLOBAL log_output='TABLE'")
    query(c,"TRUNCATE TABLE mysql.general_log")
    own=scalar(c,"SELECT CONNECTION_ID()")
    try:
        query(c,"SET GLOBAL general_log=ON")
        response=fetch_api(session,params)
    finally:
        query(c,"SET GLOBAL general_log=OFF")
    log=query(c,"SELECT event_time,thread_id,command_type,argument FROM mysql.general_log WHERE thread_id<>%s ORDER BY event_time",(own,))
    for row in log:
        if isinstance(row["argument"], bytes):
            row["argument"]=row["argument"].decode("utf-8")
    tid, = {r["thread_id"] for r in log if "SELECT COUNT(*) FROM owner_post" in r["argument"]}
    selects=[r["argument"].strip() for r in log if r["thread_id"]==tid and r["command_type"] in ("Query","Execute") and r["argument"].lstrip().lower().startswith("select")]
    main=[s for s in selects if re.search(r"FROM\s+owner_post\s",s,re.I)]
    count=[s for s in main if re.search(r"SELECT\s+COUNT\(\*\)",s,re.I)]
    listing=[s for s in main if re.search(r"SELECT\s+id, owner_id",s,re.I)]
    assert len(count)==1 and len(listing)==1,(name,page,log)
    body=response.json()["data"]
    assert body["totalElements"]==EXPECTED[name] and len(body["items"])==20
    assert all(set(item)==FIELDS for item in body["items"])
    record={"condition":name,"page":page,"size":20,"request":params,"status":response.status_code,
        "count_omitted":False,"native_bindings":{**params,"offset":page*20,"size":20,
        "titlePattern":"%교대%" if name=="contains" else None,
        "in_values":re.findall(r"IN [(]([^)]+)[)]"," ".join(selects))},
        "sql":selects,"general_log":log,"response":body}
    dump(out/f"capture/{name}-p{page}.json",record)
    return record,count[0],listing[0]

def instrumentation(c):
    query(c,"UPDATE performance_schema.setup_consumers SET ENABLED='YES' WHERE NAME IN ('events_statements_current','events_statements_history','events_statements_history_long')")
    query(c,"UPDATE performance_schema.setup_instruments SET ENABLED='YES',TIMED='YES' WHERE NAME LIKE 'statement/%'")
    return scalar(c,"SELECT THREAD_ID FROM performance_schema.threads WHERE PROCESSLIST_ID=CONNECTION_ID()")

def event_for(c,thread,sql):
    rows=query(c,"SELECT ROWS_EXAMINED,ROWS_SENT,TIMER_WAIT/1000000000 server_ms FROM performance_schema.events_statements_history_long WHERE THREAD_ID=%s AND SQL_TEXT=%s ORDER BY EVENT_ID DESC LIMIT 1",(thread,sql))
    if len(rows)!=1: raise RuntimeError("SQL 처리 행 수 수집 실패")
    return rows[0]

def plan(c,sql,path):
    traditional=query(c,"EXPLAIN "+sql)
    tree=query(c,"EXPLAIN ANALYZE "+sql)
    dump(path,{"sql":sql,"explain":traditional,"explain_analyze":tree})

def measure_sql(c,thread,sql,case,kind,writer):
    reference=None
    samples=[]
    for iteration in range(35):
        start=time.perf_counter_ns()
        result=query(c,sql)
        elapsed=(time.perf_counter_ns()-start)/1e6
        digest=hashlib.sha256(json.dumps(result,default=str,ensure_ascii=False,sort_keys=True).encode()).hexdigest()
        if reference is None: reference=digest
        assert reference==digest,"SQL 결과 변경 감지"
        event=event_for(c,thread,sql)
        row={"case":case,"kind":kind,"phase":"warmup" if iteration<5 else "measure","iteration":iteration+1,
            "ms":elapsed,"rows_examined":event["ROWS_EXAMINED"],"rows_sent":event["ROWS_SENT"],"server_ms":event["server_ms"],"result_sha256":digest}
        writer.writerow(row)
        if iteration>=5:samples.append(row)
    return summarize(case,kind,samples)

def summarize(case,kind,samples):
    values=sorted(float(s["ms"]) for s in samples)
    return {"case":case,"kind":kind,"n":len(samples),"median_ms":statistics.median(values),"p95_ms":values[math.ceil(.95*len(values))-1],
        "rows_examined_min":min(int(s["rows_examined"]) for s in samples),"rows_examined_max":max(int(s["rows_examined"]) for s in samples)}

def measure_api(c,thread,session,name,page,reference,writer,out):
    samples=[]; events=[]
    for iteration in range(35):
        query(c,"TRUNCATE TABLE performance_schema.events_statements_history_long")
        start=time.perf_counter_ns()
        response=fetch_api(session,params_for(name,page))
        elapsed=(time.perf_counter_ns()-start)/1e6
        data=response.json()["data"]
        assert data==reference,"API 글 순서·공개 필드·건수 변경 감지"
        statements=query(c,"""SELECT THREAD_ID,EVENT_ID,SQL_TEXT,ROWS_EXAMINED,ROWS_SENT,TIMER_WAIT/1000000000 server_ms
            FROM performance_schema.events_statements_history_long WHERE THREAD_ID<>%s AND SQL_TEXT IS NOT NULL
            AND LOWER(SQL_TEXT) LIKE 'select%%' ORDER BY THREAD_ID,EVENT_ID""",(thread,))
        request_thread, = [s['THREAD_ID'] for s in statements if 'SELECT COUNT(*) FROM owner_post' in s['SQL_TEXT']]
        others=[s for s in statements if s['THREAD_ID']!=request_thread]
        if others:
            dump(out/f"other-threads/{name}-p{page}-{iteration+1}.json",others)
        statements=[s for s in statements if s['THREAD_ID']==request_thread]
        assert sum("SELECT COUNT(*)"  in s["SQL_TEXT"] for s in statements)==1,"COUNT 수집 불일치"
        assert sum("SELECT id, owner_id" in s["SQL_TEXT"] for s in statements)==1,"목록 SQL 수집 불일치"
        assert sum("display_name AS displayName" in s["SQL_TEXT"] for s in statements)==1
        assert sum(s["SQL_TEXT"]=="SELECT @@session.transaction_isolation" for s in statements)==1
        assert len(statements)==(5 if name in ("kim","lee") else 4),len(statements)
        events.append({"iteration":iteration+1,"statements":statements})
        row={"case":f"{name}-p{page}","kind":"api","phase":"warmup" if iteration<5 else "measure","iteration":iteration+1,
            "ms":elapsed,"rows_examined":sum(s["ROWS_EXAMINED"] for s in statements),"rows_sent":sum(s["ROWS_SENT"] for s in statements),
            "server_ms":sum(float(s["server_ms"]) for s in statements),
            "result_sha256":hashlib.sha256(json.dumps(data,ensure_ascii=False,sort_keys=True).encode()).hexdigest()}
        writer.writerow(row)
        if iteration>=5:samples.append(row)
    dump(out/f"api-statements/{name}-p{page}.json",events)
    return summarize(f"{name}-p{page}","api",samples)

def measure(out,stage,compare):
    out.mkdir(parents=True,exist_ok=False)
    with connect() as c, requests.Session() as session:
        hashes,indexes=snapshot(c,out)
        if stage=="baseline":
            assert {r["Column_name"] for r in indexes["owner_post"]}=={"id","owner_id"} and len(indexes["owner_post"])==2,"기준 인덱스 불일치"
        verify(c,out)
        query(c,"ANALYZE TABLE owner,owner_post")
        thread=instrumentation(c)
        dump(out/"instrumentation.json",query(c,"SELECT * FROM performance_schema.setup_consumers WHERE NAME LIKE 'events_statements%%'"))
        login(session)
        captures={}
        for name,page in CASES:
            if name!="prefix": captures[(name,page)]=capture(c,session,name,page,out)
        # 기준 응답은 이후 인덱스 적용에서도 data 객체 전체를 대조한다.
        responses={f"{n}-p{p}":v[0]["response"] for (n,p),v in captures.items()}
        dump(out/"responses.json",responses)
        if compare:
            assert responses==json.loads((compare/"responses.json").read_text(encoding="utf-8")),"이전 단계와 응답 불일치"
            if stage!="baseline": assert hashes==json.loads((compare/"source-sha256.json").read_text(encoding="utf-8")),"비교 앱 소스 불일치"
            assert (out/"verification.json").read_bytes()==(compare/"verification.json").read_bytes(),"비교 데이터 분포 불일치"
        summary=[]
        with (out/"samples.csv").open("w",newline="",encoding="utf-8") as f:
            writer=csv.DictWriter(f,fieldnames=["case","kind","phase","iteration","ms","rows_examined","rows_sent","server_ms","result_sha256"])
            writer.writeheader()
            for name,page in CASES:
                case=f"{name}-p{page}"
                source=captures[("contains" if name=="prefix" else name,page)]
                _,count,listing=source
                if name=="prefix":
                    assert "%교대%" in count and "%교대%" in listing
                    count=count.replace("%교대%","교대%")
                    listing=listing.replace("%교대%","교대%")
                    dump(out/f"capture/{case}.json",{"condition":"SQL 대조군","api":"미실행: 접두 검색 API는 명세 대상이 아님",
                        "source":f"contains-p{page}","change":"패턴만 %교대% → 교대%","native_bindings":{"title":"교대%","size":20,"offset":page*20},
                        "count_sql":count,"list_sql":listing})
                assert next(iter(query(c,count)[0].values()))==EXPECTED[name]
                rows=query(c,listing)
                assert len(rows)==20
                if name!="prefix":assert [r["id"] for r in rows]==[r["id"] for r in source[0]["response"]["items"]]
                for kind,sql in (("count",count),("list",listing)):
                    plan(c,sql,out/f"plans/{case}-{kind}.json")
                    summary.append(measure_sql(c,thread,sql,case,kind,writer));f.flush()
                if name!="prefix":
                    # 추가 작성자 조회도 실제 호출별 실행 계획과 단독 SQL 측정을 보존한다.
                    extras=list(dict.fromkeys(s for s in source[0]["sql"] if s not in (count,listing,"SELECT @@session.transaction_isolation")))
                    for i,sql in enumerate(extras):
                        plan(c,sql,out/f"plans/{case}-author-{i+1}.json")
                        summary.append(measure_sql(c,thread,sql,case,f"author-{i+1}",writer))
                    summary.append(measure_api(c,thread,session,name,page,source[0]["response"],writer,out));f.flush()
                dump(out/"summary.json",summary)
                print(f"완료 {case}: 목록·COUNT"+("·API" if name!="prefix" else " SQL 대조군"),flush=True)
        verify(c,out/"after")
        assert (out/"verification.json").read_bytes()==(out/"after/verification.json").read_bytes(),"측정 중 데이터 변경 감지"
        after={t:query(c,f"SHOW INDEX FROM {t}") for t in indexes}
        dump(out/"indexes-after.json",after)
        definitions=lambda state:{table:[{k:v for k,v in row.items() if k!="Cardinality"} for row in rows] for table,rows in state.items()}
        assert definitions(after)==definitions(indexes),"측정 중 인덱스 정의 변경 감지"
        assert scalar(c,"SELECT @@GLOBAL.general_log")==0
        after_hashes={str(p.relative_to(ROOT)):hashlib.sha256(p.read_bytes()).hexdigest()
            for p in sorted((ROOT/"src").rglob("*")) if p.is_file()}
        assert hashes==after_hashes,"측정 중 앱 소스 변경 감지"
        dump(out/"completion.json",{"complete":True,"cases":len(CASES),"api_cases":8,"warmup":5,"measure":30,"writes":0,"indexes_unchanged":True,"source_unchanged":True})

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action",choices=["init","seed","verify","measure"])
    parser.add_argument("--out",type=Path,default=ROOT/"build/board-perf-seed")
    parser.add_argument("--stage",default="baseline")
    parser.add_argument("--compare-to",type=Path)
    args=parser.parse_args()
    assert cmd("git","branch","--show-current")=="feat/175-owner-board-backend","대상 브랜치 불일치"
    if args.action=="init":init_schema()
    elif args.action=="seed":dump(args.out/"seed.json",seed())
    elif args.action=="verify":
        with connect() as c:verify(c,args.out)
    else:measure(args.out,args.stage,args.compare_to)

if __name__=="__main__":
    try: main()
    except Exception as error:
        if "--out" in sys.argv:
            failure_out=Path(sys.argv[sys.argv.index("--out")+1])
            dump(failure_out/"failure.json",{"complete":False,"type":type(error).__name__,"message":str(error),"utc":datetime.utcnow().isoformat()+"Z"})
        print(f"중단: {type(error).__name__}: {error}",file=sys.stderr,flush=True)
        raise

