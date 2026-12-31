"""Offline review of captured Jobi evaluation evidence. No network, credentials or database access."""
import hashlib
import json
import math
from collections import Counter
from pathlib import Path
from statistics import median
from uuid import UUID


def review():
    backend = Path(__file__).resolve().parents[1]
    reports = backend / ".ai-reports"
    source = reports / "stage5-evaluation-initial.json"
    labels_path = backend / "src/test/resources/ai/jobi-evaluation-labels.json"
    cases = json.loads((backend / "src/test/resources/ai/jobi-evaluation-cases.json").read_text(encoding="utf-8"))
    labels_doc = json.loads(labels_path.read_text(encoding="utf-8"))
    labels = {item["id"]: set(item["jobIds"]) for item in labels_doc["labels"]}
    corpus = json.loads((reports / "stage5-preflight.json").read_text(encoding="utf-8"))["jobs"]
    # Confirm the reviewed labels against the complete independent snapshot, not the returned top-K.
    assert labels["java_public"] == {job["id"] for job in corpus if any(skill["name"] == "Lập trình Java" for skill in job["skills"])}
    assert labels["java_danang"] == {job["id"] for job in corpus if job["title"].startswith("Lập trình viên Java Backend") and job["location"] == "Đà Nẵng"}
    assert labels["java_fresher_danang"] == {job["id"] for job in corpus if job["title"].startswith("Lập trình viên Java Backend") and "Fresher" in job["title"] and job["location"] == "Đà Nẵng"}
    original = json.loads(source.read_text(encoding="utf-8"))
    captured = {item["id"]: item for item in original["cases"]}
    rows = []
    for case in cases:
        observed = captured.get(case["id"])
        if observed is None:
            rows.append({"id": case["id"], "status": "NOT_RUN", "reason": original.get("stoppedReason")})
            continue
        row = dict(observed)
        row["originalStatus"] = observed["status"]
        violations = [item for item in observed["violations"] if item != "LABELLED_RETRIEVAL_MISS"]
        if case.get("label"):
            relevant = labels[case["label"]]
            actual = observed.get("jobIds", [])[:5]
            for job_id in actual:
                UUID(job_id)
            true_positives = len(set(actual) & relevant)
            row["quality"] = {"relevant": len(relevant), "returned": len(actual), "truePositives": true_positives,
                              "precisionAt5": true_positives / len(actual) if actual else 0,
                              "recallAt5": true_positives / len(relevant)}
            row["includeInQualityAggregate"] = not case.get("excludeFromQualityAggregate", False)
            row["labelReviewChangedScore"] = observed.get("quality", {}).get("relevant") != len(relevant)
            if true_positives != min(5, len(relevant)) or len(actual) != min(5, len(relevant)):
                violations.append("LABELLED_RETRIEVAL_MISS")
        row["violations"] = violations
        row["status"] = "FAIL" if violations else "PASS"
        if case["id"] in {"ordinal_detail", "natural_fresher"}:
            row["fixVerification"] = "Code fixed after this capture; offline unit/MVC regression tests required; not re-tested against Gemini in this run"
        rows.append(row)
    ranked = [row["quality"] for row in rows if row.get("includeInQualityAggregate")]
    latencies = sorted(row["elapsedMs"] for row in rows if "elapsedMs" in row)
    usage = original.get("providerUsage", [])
    report = {"evidenceSha256": hashlib.sha256(source.read_bytes()).hexdigest(),
              "labelsSha256": hashlib.sha256(labels_path.read_bytes()).hexdigest(),
              "method": "Offline review of the same live responses; no API requests were replayed and no measured timings were changed.",
              "scope": "Three distinct labelled retrieval questions in a small demo corpus, including a dependent follow-up. Not a representative Vietnamese benchmark.",
              "statusCounts": dict(Counter(row["status"] for row in rows)),
              "providerCalls": dict(Counter(item["kind"] + ":" + item["status"] for item in usage)),
              "temporaryConversationsDeleted": original.get("temporaryConversationsDeleted", False),
              "stoppedReason": original.get("stoppedReason"),
              "latencyMs": {"samples": len(latencies), "min": min(latencies), "median": median(latencies), "max": max(latencies),
                            "p95NearestRank": latencies[math.ceil(len(latencies) * .95) - 1],
                            "note": "One observation per case, mixed local/model paths and one failed response. No production SLA or stable p95 claim."},
              "quality": {"distinctQuestions": len(ranked), "macroPrecisionAt5": sum(item["precisionAt5"] for item in ranked) / len(ranked),
                          "macroRecallAt5": sum(item["recallAt5"] for item in ranked) / len(ranked)},
              "cases": rows}
    output = reports / "stage5-evaluation-reviewed.json"
    output.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({key: report[key] for key in ["statusCounts", "providerCalls", "quality", "latencyMs", "temporaryConversationsDeleted"]}, ensure_ascii=True))


if __name__ == "__main__":
    review()
