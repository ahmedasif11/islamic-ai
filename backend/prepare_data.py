"""
STEP 1: Aapke dataset ko ek saaf (clean) file mein badalna.

Ye script aapke `data/dataset_output/` folder ki files parhta hai, kharab
records chhor deta hai, lambe texts ko chhote "chunks" mein todta hai, aur
sab kuch ek file `data/islamic_data.jsonl` mein likh deta hai.

Chalane ka tareeqa (backend folder mein):
    python prepare_data.py

Kaun si files use hoti hain:
    quran.jsonl            -> Quran ka Urdu tarjuma (Fateh Muhammad Jalandhry)
    hadith_bukhari.jsonl   -> Sahih Bukhari (Arabic + Urdu)
    hadith_muslim.jsonl    -> Sahih Muslim (Arabic + Urdu)
    tafsir.jsonl           -> Tafsir Ibn Kathir (Urdu)
    fiqh_shafii.jsonl      -> Al-Umm, Imam Shafi'i (sirf Arabic)

Kaun si files CHHOR di gayi hain (PDF se text sahih nahi nikla, OCR chahiye):
    tafsir_israr.jsonl, bayan-ul-quran-*.json, bahar-e-shariat-*.json,
    fiqh_shafii_urdu.jsonl, aur 1.json ... 114.json (ye tafsir.jsonl hi ki copy hain)

data/extra/ mein Quran ka Arabic text, Mufti Taqi Usmani ka English tarjuma,
aur Bukhari/Muslim ka English tarjuma hai (github.com/fawazahmed0 se).
"""
import json
import re
from pathlib import Path

BASE = Path(__file__).parent
RAW = BASE / "data" / "dataset_output"
EXTRA = BASE / "data" / "extra"
OUT = BASE / "data" / "islamic_data.jsonl"

CHUNK_CHARS = 1200     # ek chunk zyada se zyada itne characters
OVERLAP_SENTENCES = 1  # agle chunk mein pichle chunk ka aakhri jumla bhi (context na toote)

CONTROL_CHARS = re.compile(r"[\x00-\x08\x0b\x0c\x0e-\x1f]")


def load_jsonl(path):
    with open(path, encoding="utf-8") as f:
        for line in f:
            line = line.strip()
            if line:
                yield json.loads(line)


def load_json(name):
    with open(EXTRA / name, encoding="utf-8") as f:
        return json.load(f)


def clean(text):
    if not text:
        return ""
    text = CONTROL_CHARS.sub(" ", text)
    return re.sub(r"\s+", " ", text).strip()


def is_good_text(text, min_len=20):
    """Text kaafi lamba ho aur zyada tar Arabic/Urdu/English letters par mushtamil ho."""
    if len(text) < min_len:
        return False
    letters = sum(1 for c in text if c.isalpha())
    return letters / len(text) > 0.6


def split_into_chunks(text, max_chars=CHUNK_CHARS):
    """Lambe text ko jumlon (۔ ؟ . ? !) par tod kar chhote hisson mein baantna."""
    if len(text) <= max_chars:
        return [text]
    sentences = [s.strip() for s in re.split(r"(?<=[۔؟\.\?!])\s+", text) if s.strip()]
    chunks, current = [], []
    for sent in sentences:
        # bohat lamba jumla ho to usay seedha kaat do
        while len(sent) > max_chars:
            if current:
                chunks.append(" ".join(current))
                current = []
            chunks.append(sent[:max_chars])
            sent = sent[max_chars:]
        if current and len(" ".join(current)) + len(sent) + 1 > max_chars:
            chunks.append(" ".join(current))
            current = current[-OVERLAP_SENTENCES:] if OVERLAP_SENTENCES else []
        current.append(sent)
    if current:
        chunks.append(" ".join(current))
    return chunks


def record(**kw):
    """Har record ka ek hi format. Khali fields "" rahengi (ChromaDB None qubool nahi karta)."""
    base = {
        "id": "", "type": "", "book": "", "ref": "", "url": "",
        "arabic": "", "urdu": "", "english": "",
        "grade": "", "chapter": "", "embed_text": "",
    }
    base.update({k: ("" if v is None else v) for k, v in kw.items()})
    return base


def build_quran(surahs):
    arabic = load_json("quran_arabic.json")
    english = load_json("quran_english_taqi_usmani.json")
    for r in load_jsonl(RAW / "quran.jsonl"):
        s, a = r["surah"], r["ayah"]
        key = f"{s}:{a}"
        name = surahs[str(s)]["name"]
        urdu = clean(r.get("text_ur"))
        eng = clean(english.get(key, ""))
        if not urdu:
            continue
        yield record(
            id=f"quran_{s}_{a}",
            type="quran",
            book="Quran (Urdu: Fateh Muhammad Jalandhry, English: Mufti Taqi Usmani)",
            ref=f"Surah {name} {s}:{a}",
            url=f"https://quran.com/{s}/{a}",
            arabic=clean(arabic.get(key, "")),
            urdu=urdu,
            english=eng,
            grade="Quran",
            chapter=surahs[str(s)]["arabic"],
            embed_text=f"Surah {name} ({surahs[str(s)]['english']}) {s}:{a}. {eng} {urdu}",
        )


def build_hadith(file_name, key, book_name):
    eng_data = load_json(f"{key}_english.json")
    sections, english = eng_data["sections"], eng_data["hadiths"]
    skipped = 0
    for r in load_jsonl(RAW / file_name):
        if r.get("status") == "corrupt":
            skipped += 1
            continue
        num = r["hadith_number"]
        urdu = clean(r.get("text_ur"))
        arabic = clean(r.get("text_ar"))
        eng = clean(english.get(str(num), ""))
        if not is_good_text(urdu) and not is_good_text(eng):
            skipped += 1
            continue
        section_no = str((r.get("reference") or {}).get("book", ""))
        chapter = sections.get(section_no, "")
        if num == 0:  # Sahih Muslim ka muqaddimah (introduction), hadith nahi
            ref, grade = f"{book_name}, Muqaddimah (Introduction)", "Introduction"
        else:
            ref, grade = f"{book_name} {num}", "Sahih"
        url = f"https://sunnah.com/{key}:{num}" if key == "bukhari" and num else ""
        # Urdu text lamba ho to chunks; English poori hadith har chunk ke saath rahegi
        urdu_parts = split_into_chunks(urdu) if urdu else [""]
        for i, part in enumerate(urdu_parts):
            suffix = f" (part {i + 1}/{len(urdu_parts)})" if len(urdu_parts) > 1 else ""
            yield record(
                id=f"{key}_{num}" + (f"_c{i}" if len(urdu_parts) > 1 else ""),
                type="hadith",
                book=book_name,
                ref=ref + suffix,
                url=url,
                arabic=arabic,
                urdu=part,
                english=eng,
                grade=grade,
                chapter=chapter,
                embed_text=f"{book_name}, Book of {chapter}. {eng[:1500]} {part}",
            )
    print(f"   {book_name}: {skipped} kharab/khali records chhore")


def build_tafsir(surahs):
    for r in load_jsonl(RAW / "tafsir.jsonl"):
        text = clean(r.get("text_ur"))
        if not is_good_text(text):
            continue
        s, a1, a2 = r["surah"], r["ayah_from"], r["ayah_to"]
        name = surahs[str(s)]["name"]
        ayat = f"{a1}" if a1 == a2 else f"{a1}-{a2}"
        parts = split_into_chunks(text)
        for i, part in enumerate(parts):
            yield record(
                id=f"{r['id']}_c{i}",
                type="tafsir",
                book=r.get("tafsir", "Tafsir Ibn Kathir (Urdu)"),
                ref=f"Tafsir Ibn Kathir, Surah {name} {s}:{ayat} (part {i + 1}/{len(parts)})",
                url=f"https://quran.com/{s}/{a1}",
                urdu=part,
                grade="Tafsir",
                chapter=surahs[str(s)]["arabic"],
                embed_text=f"Tafsir Surah {name} ayat {ayat}. {part}",
            )


def build_fiqh():
    for r in load_jsonl(RAW / "fiqh_shafii.jsonl"):
        text = clean(r.get("text_ar"))
        if not is_good_text(text):
            continue
        parts = split_into_chunks(text)
        for i, part in enumerate(parts):
            yield record(
                id=f"{r['id']}_c{i}",
                type="fiqh",
                book=f"{r.get('book', 'Al-Umm')} ({r.get('author', '')}, Shafi'i)",
                ref=f"Al-Umm vol {r.get('volume')} p. {r.get('page_start')} {r.get('section', '')}",
                arabic=part,
                grade="Fiqh (Shafi'i)",
                chapter=clean(r.get("section", "")),
                embed_text=f"{r.get('section', '')} {part}",
            )


def main():
    if not RAW.exists():
        raise SystemExit(
            f"Folder nahi mila: {RAW}\n"
            "Apni zip 'dataset_output' ko backend/data/ ke andar unzip karein."
        )
    surahs = load_json("surah_names.json")
    counts = {}
    with open(OUT, "w", encoding="utf-8") as out:
        steps = [
            ("quran", lambda: build_quran(surahs)),
            ("bukhari", lambda: build_hadith("hadith_bukhari.jsonl", "bukhari", "Sahih al-Bukhari")),
            ("muslim", lambda: build_hadith("hadith_muslim.jsonl", "muslim", "Sahih Muslim")),
            ("tafsir", lambda: build_tafsir(surahs)),
            ("fiqh", build_fiqh),
        ]
        for name, fn in steps:
            print(f"-> {name} ...")
            n = 0
            for rec in fn():
                rec["collection"] = name  # ingest.py mein filter ke liye
                out.write(json.dumps(rec, ensure_ascii=False) + "\n")
                n += 1
            counts[name] = n
            print(f"   {n} chunks")
    print("\nMukammal! File:", OUT)
    print("Total chunks:", sum(counts.values()), counts)


if __name__ == "__main__":
    main()
