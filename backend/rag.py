"""
RAG pipeline: (1) sawal ki embedding -> (2) ChromaDB se milte-julte sources -> (3) Ollama se jawab -> (4) explanation
"""
import time

import chromadb
import ollama
from sentence_transformers import SentenceTransformer

import config
from explain import explain

TYPE_LABEL = {"quran": "Quran", "hadith": "Hadith", "tafsir": "Tafsir", "fiqh": "Fiqh"}

LEVEL_GUIDE = {
    "beginner": "The user is a beginner: use very simple words, keep it short (4-6 sentences).",
    "intermediate": "The user has some knowledge: give a clear answer with moderate detail.",
    "advanced": "The user is advanced: give a detailed answer and mention differences in the sources if any.",
}

SYSTEM_PROMPT = """You are "Islamic AI Assistant", a careful assistant for learning about Islam.
STRICT RULES:
1. Answer ONLY from the numbered SOURCES given in the user's message. Do not use outside knowledge.
2. After every sentence that uses a source, add its number in square brackets, like [1] or [2].
3. NEVER write any Quran verse or hadith that is not in the sources. Do not quote Arabic text; the app shows it.
4. If the sources do not answer the question, reply only: "{no_answer}"
5. Do not give fatwas. For personal religious rulings, advise asking a qualified scholar (aalim/mufti).
6. {level}
7. Write the whole answer in {language}.{script}"""

NO_ANSWER = {
    "Urdu": "معذرت، اس سوال کے لیے میرے پاس کافی مستند حوالہ جات موجود نہیں ہیں۔",
    "English": "Sorry, I don't have enough authentic sources to answer this question.",
}


class RAG:
    def __init__(self):
        print("Loading embedding model:", config.EMBED_MODEL)
        self.embedder = SentenceTransformer(config.EMBED_MODEL)
        self.col = chromadb.PersistentClient(path=config.CHROMA_DIR).get_or_create_collection(
            config.COLLECTION, metadata={"hnsw:space": "cosine"})
        self.llm = ollama.Client(host=config.OLLAMA_HOST)
        print("Documents in DB:", self.col.count())

    # ---------- helpers ----------
    def embed(self, texts):
        return self.embedder.encode(texts, normalize_embeddings=True)

    def doc_count(self):
        return self.col.count()

    def ollama_ok(self):
        try:
            names = [m.get("model") or m.get("name") for m in self.llm.list()["models"]]
            return True, names
        except Exception as e:  # noqa: BLE001
            return False, str(e)

    @staticmethod
    def _where(source_types):
        types = [t for t in source_types if t in TYPE_LABEL]
        if not types or len(types) == len(TYPE_LABEL):
            return None
        return {"type": types[0]} if len(types) == 1 else {"type": {"$in": types}}

    # ---------- 1 + 2: retrieval ----------
    def retrieve(self, query, k=config.TOP_K, source_types=(), exclude_ids=()):
        q_emb = self.embed(["query: " + query])
        res = self.col.query(
            query_embeddings=q_emb.tolist(),
            n_results=k + len(exclude_ids),
            where=self._where(source_types),
            include=["metadatas", "distances", "embeddings"],
        )
        sources, embs = [], []
        for i, sid in enumerate(res["ids"][0]):
            if sid in exclude_ids:
                continue
            m = res["metadatas"][0][i]
            sources.append({
                "num": len(sources) + 1,
                "id": sid,
                "type": m.get("type", ""),
                "type_label": TYPE_LABEL.get(m.get("type", ""), ""),
                "book": m.get("book", ""),
                "ref": m.get("ref", ""),
                "url": m.get("url", ""),
                "chapter": m.get("chapter", ""),
                "grade": m.get("grade", ""),
                "arabic": m.get("arabic", ""),
                "urdu": m.get("urdu", ""),
                "english": m.get("english", ""),
                "similarity": round(1 - float(res["distances"][0][i]), 4),
            })
            embs.append(res["embeddings"][0][i])
            if len(sources) == k:
                break
        return sources, embs

    # ---------- 3: generation ----------
    @staticmethod
    def _source_text(s, language):
        order = ["english", "urdu", "arabic"] if language == "English" else ["urdu", "english", "arabic"]
        text = next((s[f] for f in order if s.get(f)), "")
        if len(text) > config.SOURCE_CHARS_IN_PROMPT:
            text = text[:config.SOURCE_CHARS_IN_PROMPT] + " ..."
        return text

    def generate(self, question, sources, language, level, history):
        context = "\n\n".join(
            f"[{s['num']}] ({s['type_label']}) {s['ref']}\n{self._source_text(s, language)}" for s in sources
        )
        system = SYSTEM_PROMPT.format(
            no_answer=NO_ANSWER.get(language, NO_ANSWER["English"]),
            level=LEVEL_GUIDE.get(level, LEVEL_GUIDE["beginner"]),
            language=language,
            script=" Use Urdu script (اردو), not Roman Urdu or Hindi." if language == "Urdu" else "",
        )
        messages = [{"role": "system", "content": system}]
        for h in history:  # personalization: pichli baatein yaad rakhna
            messages.append({"role": "user", "content": h["question"]})
            messages.append({"role": "assistant", "content": (h["answer"] or "")[:400]})
        messages.append({"role": "user", "content": f"SOURCES:\n{context}\n\nQUESTION: {question}"})
        reply = self.llm.chat(
            model=config.OLLAMA_MODEL,
            messages=messages,
            options={"temperature": config.TEMPERATURE, "num_ctx": config.NUM_CTX},
        )
        return reply["message"]["content"].strip()

    # ---------- poora pipeline ----------
    def ask(self, question, language="Urdu", level="beginner", source_types=(), history=()):
        pipeline = []

        t = time.time()
        # Chhota follow-up sawal ("aur iski fazilat?") ho to pichla sawal bhi search mein jor do
        search_query = question
        if history and len(question.split()) < 6:
            search_query = f"{history[-1]['question']} {question}"
        sources, embs = self.retrieve(search_query, source_types=source_types)
        pipeline.append({
            "step": "Retrieval",
            "detail": f"'{search_query[:80]}' ko embedding mein badla aur {self.doc_count()} chunks mein se "
                      f"top {len(sources)} dhoonde",
            "ms": int((time.time() - t) * 1000),
        })

        t = time.time()
        if sources:
            answer = self.generate(question, sources, language, level, history)
        else:
            answer = NO_ANSWER.get(language, NO_ANSWER["English"])
        pipeline.append({
            "step": "Generation",
            "detail": f"{config.OLLAMA_MODEL} ko {len(sources)} sources + {len(history)} pichli baatein di gayin",
            "ms": int((time.time() - t) * 1000),
        })

        t = time.time()
        explanation = explain(question, search_query, answer, sources, embs, self, pipeline)
        pipeline.append({
            "step": "Explanation",
            "detail": "Citations, keyword match, jumla-wise attribution aur confidence nikala",
            "ms": int((time.time() - t) * 1000),
        })
        return {"answer": answer, "sources": sources, "explanation": explanation}

    # `explain.py` embedder.encode() call karta hai
    def encode(self, texts):
        return self.embed(texts)
