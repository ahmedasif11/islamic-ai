"""Personalization: user ki settings, chat history, bookmarks aur feedback (SQLite)."""
import json
import sqlite3
from contextlib import contextmanager

import config

SCHEMA = """
CREATE TABLE IF NOT EXISTS users (
    id TEXT PRIMARY KEY,
    name TEXT DEFAULT '',
    language TEXT DEFAULT 'Urdu',
    level TEXT DEFAULT 'beginner',
    sources TEXT DEFAULT 'quran,hadith,tafsir',
    created_at TEXT DEFAULT CURRENT_TIMESTAMP
);
CREATE TABLE IF NOT EXISTS chats (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    user_id TEXT,
    question TEXT,
    answer TEXT,
    response_json TEXT,
    confidence INTEGER,
    helpful INTEGER,              -- 1 = 👍, 0 = 👎, NULL = koi feedback nahi
    created_at TEXT DEFAULT CURRENT_TIMESTAMP
);
CREATE TABLE IF NOT EXISTS bookmarks (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    user_id TEXT,
    source_id TEXT,
    source_json TEXT,
    created_at TEXT DEFAULT CURRENT_TIMESTAMP,
    UNIQUE(user_id, source_id)
);
"""


@contextmanager
def conn():
    c = sqlite3.connect(config.SQLITE_PATH)
    c.row_factory = sqlite3.Row
    try:
        yield c
        c.commit()
    finally:
        c.close()


def init():
    with conn() as c:
        c.executescript(SCHEMA)


# ---------- users ----------
def upsert_user(uid, name, language, level, sources):
    with conn() as c:
        c.execute(
            """INSERT INTO users (id, name, language, level, sources) VALUES (?,?,?,?,?)
               ON CONFLICT(id) DO UPDATE SET name=excluded.name, language=excluded.language,
               level=excluded.level, sources=excluded.sources""",
            (uid, name, language, level, sources),
        )
    return get_user(uid)


def get_user(uid):
    with conn() as c:
        row = c.execute("SELECT * FROM users WHERE id=?", (uid,)).fetchone()
    return dict(row) if row else None


# ---------- chats ----------
def save_chat(uid, question, answer, response, confidence):
    with conn() as c:
        cur = c.execute(
            "INSERT INTO chats (user_id, question, answer, response_json, confidence) VALUES (?,?,?,?,?)",
            (uid, question, answer, json.dumps(response, ensure_ascii=False), confidence),
        )
        return cur.lastrowid


def recent_chats(uid, n):
    """Sab se nayi n baatein, purani se nayi tarteeb mein."""
    with conn() as c:
        rows = c.execute(
            "SELECT question, answer FROM chats WHERE user_id=? ORDER BY id DESC LIMIT ?", (uid, n)
        ).fetchall()
    return [dict(r) for r in reversed(rows)]


def history(uid, limit=50):
    with conn() as c:
        rows = c.execute(
            "SELECT id, question, answer, confidence, helpful, created_at, response_json "
            "FROM chats WHERE user_id=? ORDER BY id DESC LIMIT ?", (uid, limit)
        ).fetchall()
    out = []
    for r in rows:
        d = dict(r)
        d["response"] = json.loads(d.pop("response_json") or "{}")
        out.append(d)
    return out


def clear_history(uid):
    with conn() as c:
        c.execute("DELETE FROM chats WHERE user_id=?", (uid,))


def set_feedback(chat_id, helpful):
    with conn() as c:
        c.execute("UPDATE chats SET helpful=? WHERE id=?", (1 if helpful else 0, chat_id))


def feedback_stats():
    with conn() as c:
        row = c.execute(
            "SELECT COUNT(*) total, SUM(helpful=1) up, SUM(helpful=0) down, AVG(confidence) avg_conf FROM chats"
        ).fetchone()
    return dict(row)


# ---------- bookmarks ----------
def add_bookmark(uid, source):
    with conn() as c:
        c.execute(
            "INSERT OR IGNORE INTO bookmarks (user_id, source_id, source_json) VALUES (?,?,?)",
            (uid, source["id"], json.dumps(source, ensure_ascii=False)),
        )


def bookmarks(uid):
    with conn() as c:
        rows = c.execute(
            "SELECT source_json, created_at FROM bookmarks WHERE user_id=? ORDER BY id DESC", (uid,)
        ).fetchall()
    return [dict(json.loads(r["source_json"]), saved_at=r["created_at"]) for r in rows]


def remove_bookmark(uid, source_id):
    with conn() as c:
        c.execute("DELETE FROM bookmarks WHERE user_id=? AND source_id=?", (uid, source_id))
