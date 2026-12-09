"""
EXPLAINABLE AI (XAI): jawab ke saath ye batana ke AI ne ye jawab KYUN diya.

Is file mein 5 techniques hain:
 1. Retrieval relevance  - har source sawal se kitna milta hai (cosine similarity)
 2. Keyword matching      - sawal ke kaunse alfaaz source mein mile
 3. Citation tracking     - AI ne jawab mein kaunse sources [1], [2] ka hawala diya
 4. Sentence attribution  - jawab ka har jumla kis source se aaya, aur kya wo waqai source se match karta hai
 5. Confidence score      - upar sab ko mila kar ek score (0-100) aur uski wajah
"""
import re

import numpy as np

import config

# similarity ko 0-1 "relevance" bar mein badalne ke liye (e5 ke scores aam taur par is range mein hote hain)
REL_MIN, REL_MAX = 0.70, 0.92

ARABIC_DIACRITICS = re.compile(r"[ً-ٰٟۖ-ۭـ]")
STOPWORDS = set("""
a an the is are was were be been of to in on at for and or but with by from as it its this that these those
what which who whom how why when where do does did can could should would will shall i you he she we they me my
your our their his her about tell please explain give
kya kia hai hain ka ki ke ko se mein me main aur ya bhi par pe ye yeh wo woh ek koi kaise kese kyun kyon
batao bataen bataiye bata hota hoti hote karna karte kar
کیا ہے ہیں کا کی کے کو سے میں اور یا بھی پر یہ وہ ایک کوئی کیسے کیوں بتائیں بتاؤ بتائے ہوتا ہوتی ہوتے کرنا
کرتے کر نے تھا تھی تھے جو جس کہ تو ہم آپ ان اس
""".split())


def normalize(text):
    text = ARABIC_DIACRITICS.sub("", text or "").lower()
    # Arabic/Urdu ke milte-julte haroof ek jaise karna
    return text.replace("ي", "ی").replace("ك", "ک").replace("ة", "ہ").replace("أ", "ا").replace("إ", "ا").replace("آ", "ا")


def tokens(text):
    return {w for w in re.findall(r"\w+", normalize(text)) if len(w) > 2 and w not in STOPWORDS and not w.isdigit()}


def relevance(sim):
    return float(min(1.0, max(0.0, (sim - REL_MIN) / (REL_MAX - REL_MIN))))


def relevance_label(sim):
    if sim >= config.SIM_HIGH:
        return "High"
    if sim >= config.SIM_LOW:
        return "Medium"
    return "Low"


def find_citations(answer):
    nums = set()
    for group in re.findall(r"\[([\d,\s]+)\]", answer):
        nums.update(int(n) for n in re.findall(r"\d+", group))
    return nums


def split_sentences(answer):
    parts = re.split(r"(?<=[۔\.\?!؟])\s+|\n+", answer)
    out = []
    for p in parts:
        p = p.strip(" -*•\t")
        plain = re.sub(r"\[[\d,\s]+\]", "", p).strip()
        if len(plain) >= 15 and len(plain.split()) >= 3:
            out.append((p, plain))
    return out


def explain(question, search_query, answer, sources, source_embs, embedder, pipeline):
    """`sources` mein har item ke paas `similarity` pehle se hai. Ye function baaki sab jor deta hai."""
    q_tokens = tokens(search_query)
    cited = find_citations(answer)
    valid_nums = {s["num"] for s in sources}

    # 1 + 2 + 3: har source ki explanation
    for s in sources:
        s["relevance"] = round(relevance(s["similarity"]), 3)
        s["relevance_label"] = relevance_label(s["similarity"])
        text_tokens = tokens(" ".join([s.get("urdu", ""), s.get("english", ""), s.get("arabic", ""), s.get("ref", "")]))
        s["matched_terms"] = sorted(q_tokens & text_tokens)[:10]
        s["cited"] = s["num"] in cited

    # 4: sentence-level attribution
    sentences = split_sentences(answer)
    attribution = []
    if sentences and len(source_embs):
        sent_embs = embedder.encode(["query: " + plain for _, plain in sentences])
        sims = np.asarray(sent_embs) @ np.asarray(source_embs).T  # dono normalized hain -> dot = cosine
        for (orig, _), row in zip(sentences, sims):
            best = int(np.argmax(row))
            own = sorted(n for n in find_citations(orig) if n in valid_nums)
            attribution.append({
                "sentence": orig,
                "cited_sources": own,
                "best_source": sources[best]["num"],
                "score": round(float(row[best]), 3),
                "supported": bool(row[best] >= config.SUPPORT_THRESHOLD),
            })
    supported = sum(a["supported"] for a in attribution)
    faithfulness = supported / len(attribution) if attribution else 0.0

    # 5: confidence aur warnings
    top_sim = max((s["similarity"] for s in sources), default=0.0)
    top_rel = relevance(top_sim)
    good_cites = cited & valid_nums
    citation_score = 1.0 if good_cites else 0.0
    score = round(100 * (0.4 * top_rel + 0.4 * faithfulness + 0.2 * citation_score))
    label = "High" if score >= 70 else "Medium" if score >= 45 else "Low"

    reasons = [
        f"Sab se acha source sawal se {top_sim:.2f} similarity par mila (relevance {top_rel:.0%}) — 40% wazan",
        f"Jawab ke {supported}/{len(attribution)} jumle sources se match karte hain — 40% wazan",
        ("AI ne sources " + ", ".join(f"[{n}]" for n in sorted(good_cites)) + " ka hawala diya — 20% wazan")
        if good_cites else "AI ne koi sahih hawala [n] nahi diya — 20% wazan (0 mila)",
    ]
    warnings = []
    if top_sim < config.SIM_LOW:
        warnings.append("Is sawal par mazboot (closely matching) sources nahi mile. Jawab ehtiyaat se parhein.")
    if not good_cites:
        warnings.append("AI ne jawab mein kisi source ka hawala nahi diya.")
    if cited - valid_nums:
        warnings.append(f"AI ne ghalat hawala number diya: {sorted(cited - valid_nums)}")
    if attribution and supported < len(attribution):
        warnings.append(f"{len(attribution) - supported} jumle kisi source se wazeh taur par match nahi karte.")

    summary = (
        f"{len(sources)} sources dhoonde gaye; AI ne {len(good_cites)} ka hawala diya. "
        f"Jawab ke {len(attribution)} me se {supported} jumle sources par mabni hain. "
        f"Confidence: {label} ({score}/100)."
    )
    return {
        "summary": summary,
        "search_query": search_query,
        "confidence": {"score": score, "label": label, "reasons": reasons},
        "faithfulness": {"score": round(faithfulness, 3), "supported": supported, "total": len(attribution)},
        "sentence_attribution": attribution,
        "warnings": warnings,
        "pipeline": pipeline,
        "method": {
            "retrieval": f"{config.EMBED_MODEL} embeddings + ChromaDB cosine search (top {len(sources)})",
            "generation": f"Ollama {config.OLLAMA_MODEL}, temperature {config.TEMPERATURE}, sirf sources se jawab",
            "attribution": f"Har jumle aur har source ki embedding similarity; >= {config.SUPPORT_THRESHOLD} = supported",
        },
    }
