"""Saari settings ek jagah. Inhein badalna ho to `.env` file mein likhein."""
import os
from pathlib import Path
from dotenv import load_dotenv

BASE = Path(__file__).parent
load_dotenv(BASE / ".env")

# --- LLM (Ollama) ---
OLLAMA_HOST = os.getenv("OLLAMA_HOST", "http://localhost:11434")
OLLAMA_MODEL = os.getenv("OLLAMA_MODEL", "llama3.2:3b")
NUM_CTX = int(os.getenv("NUM_CTX", "8192"))          # model kitna text ek saath parh sakta hai
TEMPERATURE = float(os.getenv("TEMPERATURE", "0.2"))  # kam = kam "creative", zyada sacha

# --- Embeddings + Vector DB ---
EMBED_MODEL = os.getenv("EMBED_MODEL", "intfloat/multilingual-e5-base")
CHROMA_DIR = str(BASE / "db")
COLLECTION = "islamic_texts"
DATA_FILE = BASE / "data" / "islamic_data.jsonl"

# --- Retrieval ---
TOP_K = int(os.getenv("TOP_K", "5"))
SOURCE_CHARS_IN_PROMPT = int(os.getenv("SOURCE_CHARS_IN_PROMPT", "700"))

# --- Explainability thresholds (e5 model ki cosine similarity aam taur par 0.70-0.92 hoti hai) ---
SIM_LOW = float(os.getenv("SIM_LOW", "0.75"))     # is se neeche = kamzor match
SIM_HIGH = float(os.getenv("SIM_HIGH", "0.88"))   # is se upar = bohat acha match
SUPPORT_THRESHOLD = float(os.getenv("SUPPORT_THRESHOLD", "0.80"))  # jumla source se "supported" hai?

# --- Personalization DB ---
SQLITE_PATH = str(BASE / "data" / "users.db")
HISTORY_TURNS = int(os.getenv("HISTORY_TURNS", "3"))  # pichli kitni baatein yaad rakhni hain
