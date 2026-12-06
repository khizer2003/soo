import os
import json
import time
import hashlib
import calendar

import feedparser
import requests

NEWS_FILE = "news/news.json"
KEEP_DAYS = 7
MAX_NEW_ITEMS = 25
MIN_CONFIDENCE = 60
MODELS = ["gemini-3.8-flash", "gemini-flash-latest"]
MAX_TRIES = 5

FEEDS = {
    "CoinDesk": "https://www.coindesk.com/arc/outboundfeeds/rss/",
    "Cointelegraph": "https://cointelegraph.com/rss",
    "The Block": "https://www.theblock.co/rss.xml",
    "Decrypt": "https://decrypt.co/feed",
    "BBC World": "http://feeds.bbci.co.uk/news/world/rss.xml",
    "CNBC Markets": "https://www.cnbc.com/id/10000664/device/rss/rss.html",
}

PROMPT = """You are a crypto news analyst. For each news item below, judge the likely
short-term effect on the crypto market, mainly BTC, XRP, UNI, ADA, LINK, ENA, WIF,
DOGE, DOT and SUI.

Weight by category:
- High: Fed and interest rates, inflation data, crypto regulation, SEC and ETF news,
  exchange hacks or bankruptcies, big AI or quantum computing security warnings,
  tariffs, major wars or escalations.
- Medium: Trump statements, Nasdaq and tech stocks, gold, dollar index, big news
  about one of the 10 coins.
- Low: small local events, routine price commentary, opinion pieces. Mark these neutral.

Answer ONLY with a JSON list. One object per item, in the same order, with keys:
"id" (the id given), "direction" (bullish, bearish or neutral),
"confidence" (integer 0 to 100), "summary" (two short lines), "why" (why it matters),
"coins" (list of the most affected coin symbols).
The confidence is your own estimate, not a calculated number.

News items:
"""


def load_existing():
    try:
        with open(NEWS_FILE, "r", encoding="utf-8") as f:
            data = json.load(f)
            return data if isinstance(data, list) else []
    except Exception:
        return []


def item_id(link, title):
    return hashlib.md5((link or title).encode("utf-8")).hexdigest()[:12]


def fetch_items():
    items = []
    for source, url in FEEDS.items():
        try:
            feed = feedparser.parse(url)
        except Exception as e:
            print("Feed failed:", source, e)
            continue
        for entry in feed.entries[:15]:
            title = entry.get("title", "").strip()
            link = entry.get("link", "")
            if not title:
                continue
            published = entry.get("published_parsed") or entry.get("updated_parsed")
            if published:
                ts = calendar.timegm(published)
            else:
                ts = int(time.time())
            summary = entry.get("summary", "")[:300]
            items.append({
                "id": item_id(link, title),
                "source": source,
                "title": title,
                "link": link,
                "published": ts,
                "text": summary,
            })
    return items


def ask_gemini(items):
    key = os.environ.get("GEMINI_API_KEY")
    if not key:
        print("GEMINI_API_KEY missing")
        return None
    lines = []
    for it in items:
        lines.append("id: %s | source: %s | title: %s | text: %s" % (
            it["id"], it["source"], it["title"], it["text"]))
    body = {
        "contents": [{"parts": [{"text": PROMPT + "\n".join(lines)}]}],
        "generationConfig": {"responseMimeType": "application/json"},
    }
    for attempt in range(MAX_TRIES):
        model = MODELS[attempt % len(MODELS)]
        url = ("https://generativelanguage.googleapis.com/v1beta/models/%s:generateContent?key=%s"
               % (model, key))
        try:
            r = requests.post(url, json=body, timeout=90)
            r.raise_for_status()
            text = r.json()["candidates"][0]["content"]["parts"][0]["text"]
            result = json.loads(text)
            if isinstance(result, list):
                print("Gemini ok with", model, "on try", attempt + 1)
                return result
        except Exception as e:
            print("Try", attempt + 1, "with", model, "failed:", e)
        time.sleep(10 * (attempt + 1))
    print("Gemini failed after all tries")
    return None


def main():
    existing = load_existing()
    cutoff = int(time.time()) - KEEP_DAYS * 86400
    existing = [x for x in existing if x.get("published", 0) >= cutoff]
    known = set(x.get("id") for x in existing)

    fresh = [it for it in fetch_items()
             if it["id"] not in known and it["published"] >= cutoff]
    fresh.sort(key=lambda x: x["published"], reverse=True)
    fresh = fresh[:MAX_NEW_ITEMS]
    print("New items:", len(fresh))

    if fresh:
        judged = ask_gemini(fresh)
        if judged is None:
            print("Nothing saved this run, the same items are retried next run")
        else:
            by_id = dict((j.get("id"), j) for j in judged if isinstance(j, dict))
            for it in fresh:
                j = by_id.get(it["id"])
                if not j:
                    continue
                direction = str(j.get("direction", "neutral")).lower()
                try:
                    confidence = int(j.get("confidence", 0))
                except Exception:
                    confidence = 0
                if direction not in ("bullish", "bearish"):
                    continue
                if confidence < MIN_CONFIDENCE:
                    continue
                existing.append({
                    "id": it["id"],
                    "direction": direction,
                    "confidence": confidence,
                    "title": it["title"],
                    "summary": j.get("summary", ""),
                    "why": j.get("why", ""),
                    "coins": j.get("coins", []),
                    "source": it["source"],
                    "link": it["link"],
                    "published": it["published"],
                })

    existing.sort(key=lambda x: x.get("published", 0), reverse=True)
    os.makedirs("news", exist_ok=True)
    with open(NEWS_FILE, "w", encoding="utf-8") as f:
        json.dump(existing, f, ensure_ascii=False, indent=2)
    print("Saved items:", len(existing))


if __name__ == "__main__":
    main()
