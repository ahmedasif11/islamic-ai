"""
STEP 3: API server. Mobile app isi se baat karti hai.

Chalane ka tareeqa (backend folder mein, venv active ho, aur Ollama chal raha ho):
    uvicorn main:app --host 0.0.0.0 --port 8000

Test page: http://127.0.0.1:8000/docs
"""
import random
from typing import List, Optional

from fastapi import FastAPI, HTTPException
from pydantic import BaseModel, Field

import config
import database as db
from rag import RAG

app = FastAPI(title="Islamic AI Assistant", description="RAG + Explainable AI backend", version="1.0")
db.init()
rag = RAG()

HADITH_TOPICS = ["sabr patience", "namaz prayer", "sadqa charity", "walidain parents", "ilm knowledge",
                 "sach truthfulness", "rehm mercy", "shukr gratitude", "akhlaq good character", "tauba repentance"]


# ---------- request models ----------
class UserIn(BaseModel):
    id: str
    name: str = ""
    language: str = "Urdu"          # "Urdu" ya "English"
    level: str = "beginner"         # beginner / intermediate / advanced
    sources: List[str] = Field(default_factory=lambda: ["quran", "hadith", "tafsir"])


class AskIn(BaseModel):
    user_id: str
    question: str
    language: Optional[str] = None  # na diya to user ki setting use hogi
    level: Optional[str] = None


class FeedbackIn(BaseModel):
    chat_id: int
    helpful: bool


class BookmarkIn(BaseModel):
    user_id: str
    source: dict


def user_or_default(uid):
    return db.get_user(uid) or {"id": uid, "name": "", "language": "Urdu", "level": "beginner",
                                "sources": "quran,hadith,tafsir"}


# ---------- endpoints ----------
@app.get("/")
def home():
    return {"app": "Islamic AI Assistant", "docs": "/docs"}


@app.get("/health")
def health():
    ok, models = rag.ollama_ok()
    return {
        "status": "ok" if ok else "ollama_not_running",
        "ollama": ok,
        "model": config.OLLAMA_MODEL,
        "model_installed": ok and any(config.OLLAMA_MODEL in (m or "") for m in models),
        "documents": rag.doc_count(),
        "embedding_model": config.EMBED_MODEL,
    }


@app.post("/users")
def save_user(u: UserIn):
    return db.upsert_user(u.id, u.name, u.language, u.level, ",".join(u.sources))


@app.get("/users/{uid}")
def get_user(uid: str):
    u = db.get_user(uid)
    if not u:
        raise HTTPException(404, "User nahi mila")
    return u


@app.post("/ask")
def ask(q: AskIn):
    question = q.question.strip()
    if not question:
        raise HTTPException(400, "Sawal khali hai")
    if rag.doc_count() == 0:
        raise HTTPException(503, "Database khali hai. Pehle `python ingest.py` chalayein.")
    user = user_or_default(q.user_id)
    language = q.language or user["language"]
    level = q.level or user["level"]
    history = db.recent_chats(q.user_id, config.HISTORY_TURNS)
    try:
        result = rag.ask(question, language, level, user["sources"].split(","), history)
    except Exception as e:  # noqa: BLE001
        msg = str(e)
        if "connect" in msg.lower() or "refused" in msg.lower():
            raise HTTPException(503, "Ollama nahi chal raha. Laptop par Ollama app kholein ya `ollama serve` chalayein.")
        if "not found" in msg.lower():
            raise HTTPException(503, f"Model nahi mila. `ollama pull {config.OLLAMA_MODEL}` chalayein.")
        raise HTTPException(500, f"Error: {msg}")
    result["question"] = question
    result["language"] = language
    result["personalization"] = {
        "name": user.get("name", ""), "language": language, "level": level,
        "sources": user["sources"].split(","), "history_used": len(history),
    }
    result["chat_id"] = db.save_chat(q.user_id, question, result["answer"], result,
                                     result["explanation"]["confidence"]["score"])
    return result


@app.get("/history/{uid}")
def history(uid: str, limit: int = 50):
    return {"items": db.history(uid, limit)}


@app.delete("/history/{uid}")
def clear_history(uid: str):
    db.clear_history(uid)
    return {"ok": True}


@app.post("/feedback")
def feedback(f: FeedbackIn):
    db.set_feedback(f.chat_id, f.helpful)
    return {"ok": True}


@app.get("/stats")
def stats():
    """Report ke liye: kitne sawal, kitne 👍/👎, average confidence."""
    return db.feedback_stats()


@app.get("/bookmarks/{uid}")
def list_bookmarks(uid: str):
    return {"items": db.bookmarks(uid)}


@app.post("/bookmarks")
def add_bookmark(b: BookmarkIn):
    if "id" not in b.source:
        raise HTTPException(400, "source.id zaroori hai")
    db.add_bookmark(b.user_id, b.source)
    return {"ok": True}


@app.delete("/bookmarks/{uid}/{source_id}")
def delete_bookmark(uid: str, source_id: str):
    db.remove_bookmark(uid, source_id)
    return {"ok": True}


@app.get("/daily/{uid}")
def daily(uid: str):
    """Personalized 'Aaj ki Hadith': user ke pichle sawalon ke topic se milti hadith."""
    recent = db.recent_chats(uid, 5)
    saved = {b["id"] for b in db.bookmarks(uid)}
    if recent:
        topic = " ".join(r["question"] for r in recent)
        reason = "Aapke haaliya sawalon ki base par: " + "; ".join(r["question"][:40] for r in recent[-3:])
    else:
        topic = random.choice(HADITH_TOPICS)
        reason = f"Abhi aapki koi history nahi, is liye ek aam topic chuna: {topic}"
    sources, _ = rag.retrieve(topic, k=8, source_types=["hadith"], exclude_ids=saved)
    if not sources:
        raise HTTPException(404, "Koi hadith nahi mili")
    pick = random.choice(sources)
    return {"source": pick, "reason": reason,
            "explanation": f"Top 8 milti-julti ahadith mein se ek chuni gayi (similarity {pick['similarity']:.2f})."}
