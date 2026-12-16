"""저장된 측정 증빙의 누락과 요약 계산을 검사한다. 앱·DB에는 접속하지 않는다."""
import argparse, csv, json, math, statistics
from collections import defaultdict
from pathlib import Path

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("directory",type=Path)
    args=parser.parse_args()
    root=args.directory
    completion=json.loads((root/"completion.json").read_text(encoding="utf-8"))
    assert completion["complete"] and completion["indexes_unchanged"] and completion["source_unchanged"]
    groups=defaultdict(list)
    with (root/"samples.csv").open(encoding="utf-8",newline="") as file:
        for row in csv.DictReader(file):
            groups[(row["case"],row["kind"])].append(row)
    summary=json.loads((root/"summary.json").read_text(encoding="utf-8"))
    assert len(groups)==len(summary)
    for item in summary:
        rows=groups[(item["case"],item["kind"])]
        assert len(rows)==35
        assert [int(row["iteration"]) for row in rows]==list(range(1,36))
        assert sum(row["phase"]=="warmup" for row in rows)==5
        assert sum(row["phase"]=="measure" for row in rows)==30
        assert len({row["result_sha256"] for row in rows})==1
        values=sorted(float(row["ms"]) for row in rows if row["phase"]=="measure")
        assert abs(statistics.median(values)-item["median_ms"])<1e-8
        assert abs(values[math.ceil(.95*30)-1]-item["p95_ms"])<1e-8
        if item["kind"]!="api":
            assert (root/"plans"/f'{item["case"]}-{item["kind"]}.json').is_file()
        else:
            events=json.loads((root/"api-statements"/f'{item["case"]}.json').read_text(encoding="utf-8"))
            assert len(events)==35
            capture=json.loads((root/"capture"/f'{item["case"]}.json').read_text(encoding="utf-8"))
            assert capture["count_omitted"] is False
    assert sum(item["kind"]=="api" for item in summary)==8
    assert sum(item["kind"]=="list" for item in summary)==10
    assert sum(item["kind"]=="count" for item in summary)==10
    result={"complete":True,"measurement_groups":len(groups),"warmup_samples":len(groups)*5,
        "measurement_samples":len(groups)*30,"total_samples":len(groups)*35,"plan_files":len(list((root/"plans").glob("*.json"))),
        "api_conditions":8,"list_conditions":10,"count_conditions":10,"summary_recomputed":True,
        "response_hashes_stable":True,"existing_feature_tests_executed":False}
    (root/"evidence-check.json").write_text(json.dumps(result,ensure_ascii=False,indent=2)+"\n",encoding="utf-8")
    print(json.dumps(result,ensure_ascii=False,indent=2))

if __name__=="__main__": main()
