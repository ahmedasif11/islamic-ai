"""
STEP 6: Evaluation (report ke liye numbers).

    python evaluate.py              # sirf retrieval check (jaldi, Ollama ki zarurat nahi)
    python evaluate.py --llm        # poora RAG: faithfulness, confidence, citations, time
    python evaluate.py --llm --compare   # RAG vs baghair RAG (seedha LLM) ka muqabla

Results `eval_results.csv` mein save hote hain; report mein table bana dein.
Apne sawal neeche TESTS list mein barha dein (jitne zyada, utna behtar: 30-50 achi tadaad hai).
"""
import argparse
import csv
import time

import config

# (sawal, sahih source ka id) — id data/islamic_data.jsonl se
TESTS = [
    ("What is the reward of deeds based on?", "bukhari_1"),
    ("اعمال کا دارومدار کس چیز پر ہے؟", "bukhari_1"),
    ("Islam ki buniyad kitni cheezon par hai?", "bukhari_8"),
    ("What are the five pillars Islam is built upon?", "bukhari_8"),
    ("Who is the best among Muslims according to the Prophet?", "bukhari_5027"),
    ("Is cleanliness part of faith?", "muslim_534"),
    ("صفائی ایمان کا کتنا حصہ ہے؟", "muslim_534"),
    ("Is a strong believer better than a weak believer?", "muslim_6774"),
    ("What did the Prophet say religion is? sincerity", "muslim_196"),
    ("Ayat ul Kursi: Allah, there is no god but He, the Living, the Eternal", "quran_2_255"),
    ("Fasting has been prescribed for you as it was for those before you", "quran_2_183"),
    ("روزے تم پر فرض کیے گئے", "quran_2_183"),
    ("Say, He is Allah, the One", "quran_112_1"),
    ("Allah does not burden a soul beyond what it can bear", "quran_2_286"),
]


def hit(found_ids, expected):
    for rank, fid in enumerate(found_ids, 1):
        if fid == expected or fid.startswith(expected + "_c"):
            return rank
    return 0


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--llm", action="store_true")
    p.add_argument("--compare", action="store_true")
    args = p.parse_args()

    from rag import RAG
    rag = RAG()
    rows, hits, rr = [], 0, 0.0
    for q, expected in TESTS:
        sources, _ = rag.retrieve(q, k=config.TOP_K)
        rank = hit([s["id"] for s in sources], expected)
        hits += rank > 0
        rr += 1 / rank if rank else 0
        row = {"question": q, "expected": expected, "rank": rank,
               "top_similarity": sources[0]["similarity"] if sources else 0}
        if args.llm:
            t = time.time()
            res = rag.ask(q, language="English", level="beginner")
            ex = res["explanation"]
            row.update({
                "rag_seconds": round(time.time() - t, 1),
                "confidence": ex["confidence"]["score"],
                "faithfulness": ex["faithfulness"]["score"],
                "cited": sum(s["cited"] for s in res["sources"]),
                "rag_answer": res["answer"][:300],
            })
            if args.compare:
                plain = rag.llm.chat(model=config.OLLAMA_MODEL, messages=[{"role": "user", "content": q}],
                                     options={"temperature": config.TEMPERATURE})
                row["no_rag_answer"] = plain["message"]["content"][:300]
        rows.append(row)
        print(f"rank={rank}  {q[:60]}")

    n = len(TESTS)
    print(f"\nHit@{config.TOP_K}: {hits}/{n} = {hits/n:.0%}")
    print(f"MRR: {rr/n:.3f}  (1.0 = hamesha pehle number par)")
    if args.llm:
        avg = lambda k: sum(r[k] for r in rows) / n  # noqa: E731
        print(f"Avg confidence: {avg('confidence'):.1f}   Avg faithfulness: {avg('faithfulness'):.2f}   "
              f"Avg time: {avg('rag_seconds'):.1f}s")
    with open("eval_results.csv", "w", newline="", encoding="utf-8-sig") as f:
        w = csv.DictWriter(f, fieldnames=list(rows[0].keys()))
        w.writeheader()
        w.writerows(rows)
    print("Saved: eval_results.csv")


if __name__ == "__main__":
    main()
