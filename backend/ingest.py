"""
STEP 2: Data ko vector database (ChromaDB) mein daalna.

Har chunk ko embedding (numbers ki list) mein badla jata hai aur `db/` folder
mein save hota hai. Ye kaam sirf EK DAFA karna hai.

Misaalein:
    python ingest.py                          # quran + bukhari + muslim + tafsir (default)
    python ingest.py --sources quran          # sirf Quran (jaldi test ke liye)
    python ingest.py --limit 500              # har source se sirf 500 (bohat jaldi test)
    python ingest.py --sources quran,bukhari,muslim,tafsir,fiqh   # sab kuch

Agar beech mein ruk jaye to dobara chala dein: jo pehle se save hai wo skip ho jayega.
"""
import argparse
import json
import time

import chromadb
from sentence_transformers import SentenceTransformer

import config

META_FIELDS = ["type", "book", "ref", "url", "arabic", "urdu", "english", "grade", "chapter", "collection"]


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--sources", default="quran,bukhari,muslim,tafsir")
    p.add_argument("--limit", type=int, default=0, help="har source se zyada se zyada itne chunks (0 = sab)")
    p.add_argument("--batch", type=int, default=64)
    args = p.parse_args()
    wanted = {s.strip() for s in args.sources.split(",") if s.strip()}

    if not config.DATA_FILE.exists():
        raise SystemExit("Pehle `python prepare_data.py` chalayein.")

    rows, per_source = [], {}
    with open(config.DATA_FILE, encoding="utf-8") as f:
        for line in f:
            r = json.loads(line)
            c = r["collection"]
            if c not in wanted:
                continue
            if args.limit and per_source.get(c, 0) >= args.limit:
                continue
            per_source[c] = per_source.get(c, 0) + 1
            rows.append(r)
    print("Chunks to add:", len(rows), per_source)

    print("Embedding model load ho raha hai (pehli dafa download hoga, ~1 GB)...")
    model = SentenceTransformer(config.EMBED_MODEL)
    client = chromadb.PersistentClient(path=config.CHROMA_DIR)
    col = client.get_or_create_collection(config.COLLECTION, metadata={"hnsw:space": "cosine"})
    print("Database mein pehle se:", col.count())

    start, added = time.time(), 0
    for i in range(0, len(rows), args.batch):
        batch = rows[i:i + args.batch]
        existing = set(col.get(ids=[r["id"] for r in batch], include=[])["ids"])
        batch = [r for r in batch if r["id"] not in existing]
        if batch:
            # e5 model ki shart: documents se pehle "passage: " likhna
            emb = model.encode(["passage: " + r["embed_text"] for r in batch],
                               normalize_embeddings=True, batch_size=32)
            col.add(
                ids=[r["id"] for r in batch],
                embeddings=emb.tolist(),
                documents=[r["embed_text"] for r in batch],
                metadatas=[{k: r.get(k, "") for k in META_FIELDS} for r in batch],
            )
            added += len(batch)
        done = min(i + args.batch, len(rows))
        elapsed = time.time() - start
        eta = elapsed / done * (len(rows) - done) if done else 0
        print(f"\r{done}/{len(rows)}  added={added}  ~{eta/60:.1f} min baqi   ", end="", flush=True)

    print(f"\nMukammal! Database mein ab {col.count()} chunks hain. ({(time.time()-start)/60:.1f} min)")


if __name__ == "__main__":
    main()
