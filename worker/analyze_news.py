import os
import json
import time
import hashlib
import calendar
import feedparser
import requests

NEWS_FILE = "news/news.json"
SEEN_FILE = "news/seen.json"
KEEP_DAYS = 10
MAX_NEW_ITEMS = 25
MIN_CONFIDENCE = 60

# Only send a phone notification if confidence is at least this.
NOTIFY_MIN_CONFIDENCE = 70

# The Groq model name comes from the GitHub variable GROQ_MODEL.
# If the variable is missing, this default is used.
GROQ_MODEL = os.environ.get("GROQ_MODEL") or "openai/gpt-oss-120b"
GEMINI_MODELS = ["gemini-3.8-flash", "gemini-flash-latest"]

# A new headline must contain at least one of these words to be sent to the AI.
# Add or remove words any time. Keep them in small letters.
KEYWORDS = [
    # crypto
    "bitcoin", "btc", "crypto", "ethereum", "xrp", "ripple", "cardano",
    "chainlink", "dogecoin", "polkadot", "sui ", "uniswap", "ethena", "solana",
    "stablecoin", "tether", "binance", "coinbase", "blockchain", "token",
    "altcoin", "memecoin", "defi", "etf", "sec ", "halving", "whale",
    "liquidat", "hack", "exploit", "breach", "bankrupt", "insolven",
    "rug pull", "delist", "outage",
    # security and tech
    "security", "encryption", "cryptograph", "quantum", "cyber", "nsa",
    "vulnerab", "ransomware", "artificial intelligence", " ai ", "openai",
    "nvidia", "microsoft", "google", "apple", "chip", "semiconductor",
    # rates, fed, economy
    "fed ", "federal reserve", "fomc", "powell", "interest rate", "rate cut",
    "rate hike", "inflation", "cpi", "ppi", "jobs report", "unemployment",
    "payroll", "gdp", "recession", "treasury", "bond yield", "yield",
    "central bank", "ecb", "bank of japan", "bank of england",
    "debt ceiling", "shutdown", "default",
    # politics and law
    "trump", "biden", "white house", "congress", "senate", "election", "vote",
    "tariff", "trade war", "sanction", "regulation", "lawsuit", "ban", "law ",
    "china", "russia", "ukraine", "israel", "iran", "taiwan", "north korea",
    # war and geopolitics
    "war", "missile", "invasion", "ceasefire", "attack", "nuclear", "troops",
    "escalat", "strike", "terror", "conflict", "military",
    # markets
    "gold", "silver", "oil", "dollar", "dxy", "nasdaq", "s&p", "dow", "stocks",
    "wall street", "sell-off", "selloff", "crash", "plunge", "surge", "rally",
    "record high", "market", "bank", "collapse", "crisis",
]

FEEDS = {
    "CoinDesk": "https://www.coindesk.com/arc/outboundfeeds/rss/",
    "Cointelegraph": "https://cointelegraph.com/rss",
    "The Block": "https://www.theblock.co/rss.xml",
    "Decrypt": "https://decrypt.co/feed",
    "BBC World": "http://feeds.bbci.co.uk/news/world/rss.xml",
    "CNBC Markets": "https://www.cnbc.com/id/10000664/device/rss/rss.html",
}

PROMPT = """You are a crypto news analyst. For each news item below, judge the likely short-term effect on the crypto market, mainly BTC, XRP, UNI, ADA, LINK, ENA, WIF, DOGE, DOT and SUI.

Weight by category:
- High: Fed and interest rates, inflation data, crypto regulation, SEC and ETF news, exchange hacks or bankruptcies, big AI or quantum computing security warnings, tariffs, major wars or escalations.
- Medium: Trump statements, Nasdaq and tech stocks, gold, dollar index, big news about one of the 10 coins.
- Low: small local events, routine price commentary, opinion pieces. Mark these neutral.

Answer ONLY with a JSON object that has one key called "items", whose value is a list. One object per news item, in the same order, with keys: "id" (the id given), "direction" (bullish, bearish or neutral), "confidence" (integer 0 to 100), "summary" (two short lines), "why" (why it matters), "coins" (list of the most affected coin symbols), "duration" (a very short text saying how long the effect on the market is likely to last, for example "6 hours", "2 days", "1 week"; be realistic: a one-off headline fades in hours, a rate decision or regulation can last days or weeks). The confidence and the duration are your own estimates, not calculated numbers.

News items:
"""


def load_json(path):
    try:
        with open(path, "r", encoding="utf-8") as f:
            return json.load(f)
    except Exception:
        return None


def load_existing():
    data = load_json(NEWS_FILE)
    return data if isinstance(data, list) else []


def item_id(link, title):
    return hashlib.md5((link or title).encode("utf-8")).hexdigest()[:12]


def looks_important(it):
    blob = (" " + it["title"] + " " + it["text"] + " ").lower()
    return any(k in blob for k in KEYWORDS)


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
            ts = calendar.timegm(published) if published else int(time.time())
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


def make_prompt(items):
    lines = []
    for it in items:
        lines.append("id: %s | source: %s | title: %s | text: %s" % (
            it["id"], it["source"], it["title"], it["text"]))
    return PROMPT + "\n".join(lines)


def parse_result(text):
    data = json.loads(text)
    if isinstance(data, dict):
        data = data.get("items", [])
    return data if isinstance(data, list) else None


def ask_groq(prompt):
    key = os.environ.get("GROQ_API_KEY")
    if not key:
        print("GROQ_API_KEY missing")
        return None
    print("Using Groq model:", GROQ_MODEL)
    for attempt in range(2):
        try:
            r = requests.post(
                "https://api.groq.com/openai/v1/chat/completions",
                headers={"Authorization": "Bearer " + key},
                json={
                    "model": GROQ_MODEL,
                    "messages": [{"role": "user", "content": prompt}],
                    "temperature": 0.2,
                    "response_format": {"type": "json_object"},
                },
                timeout=60,
            )
            if r.status_code >= 400:
                print("Groq error", r.status_code, r.text[:300])
            r.raise_for_status()
            text = r.json()["choices"][0]["message"]["content"]
            result = parse_result(text)
            if result is not None:
                print("Groq ok on try", attempt + 1)
                return result
        except Exception as e:
            print("Groq try", attempt + 1, "failed:", e)
        time.sleep(5)
    return None


def ask_gemini(prompt):
    key = os.environ.get("GEMINI_API_KEY")
    if not key:
        print("GEMINI_API_KEY missing")
        return None
    body = {
        "contents": [{"parts": [{"text": prompt}]}],
        "generationConfig": {"responseMimeType": "application/json"},
    }
    for model in GEMINI_MODELS:
        url = ("https://generativelanguage.googleapis.com/v1beta/models/%s:generateContent?key=%s"
               % (model, key))
        try:
            r = requests.post(url, json=body, timeout=60)
            r.raise_for_status()
            text = r.json()["candidates"][0]["content"]["parts"][0]["text"]
            result = parse_result(text)
            if result is not None:
                print("Gemini ok with", model)
                return result
        except Exception as e:
            print("Gemini", model, "failed:", e)
        time.sleep(5)
    return None


def judge(items):
    prompt = make_prompt(items)
    result = ask_groq(prompt)
    if result is None:
        print("Groq failed, trying Gemini as backup")
        result = ask_gemini(prompt)
    if result is None:
        print("Both Groq and Gemini failed")
    return result


# Sends one notification to the phone through ntfy.
# The Click header makes the tap open the app on that news card.
def send_notification(entry):
    topic = os.environ.get("NTFY_TOPIC")
    if not topic:
        print("NTFY_TOPIC missing, skipping notification")
        return
    title = "%s (%d%%)" % (entry["direction"].upper(), entry["confidence"])
    summary = entry.get("summary", "")
    if isinstance(summary, list):
        summary = " ".join(str(s) for s in summary)
    body = entry["title"] + "\n" + str(summary)
    if entry.get("duration"):
        body += "\nEffect likely lasts: " + entry["duration"]
    headers = {
        "Title": title.encode("utf-8"),
        "Priority": "high",
        "Tags": "chart_with_upwards_trend" if entry["direction"] == "bullish" else "chart_with_downwards_trend",
        "Click": "soowiged://news/" + entry["id"],
    }
    try:
        r = requests.post("https://ntfy.sh/" + topic,
                          data=body.encode("utf-8"),
                          headers=headers, timeout=20)
        print("ntfy status:", r.status_code)
    except Exception as e:
        print("ntfy failed:", e)


def main():
    existing = load_existing()
    cutoff = int(time.time()) - KEEP_DAYS * 86400
    existing = [x for x in existing if x.get("published", 0) >= cutoff]
    known = set(x.get("id") for x in existing)

    seen_data = load_json(SEEN_FILE)
    seen = set(seen_data) if isinstance(seen_data, list) else set()

    fresh = [it for it in fetch_items()
             if it["id"] not in known and it["id"] not in seen
             and it["published"] >= cutoff]
    print("New items found:", len(fresh))

    important = [it for it in fresh if looks_important(it)]
    for it in fresh:
        if it not in important:
            seen.add(it["id"])
    important.sort(key=lambda x: x["published"], reverse=True)
    important = important[:MAX_NEW_ITEMS]
    print("Important by keywords:", len(important))

    to_notify = []  # items that should trigger a phone notification

    if important:
        judged = judge(important)
        if judged is None:
            print("Nothing saved this run, the same items are retried next run")
        else:
            by_id = dict((j.get("id"), j) for j in judged if isinstance(j, dict))
            for it in important:
                seen.add(it["id"])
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
                entry = {
                    "id": it["id"],
                    "direction": direction,
                    "confidence": confidence,
                    "title": it["title"],
                    "summary": j.get("summary", ""),
                    "why": j.get("why", ""),
                    "coins": j.get("coins", []),
                    "duration": str(j.get("duration", "")),
                    "source": it["source"],
                    "link": it["link"],
                    "published": it["published"],
                }
                existing.append(entry)
                if confidence >= NOTIFY_MIN_CONFIDENCE:
                    to_notify.append(entry)

    existing.sort(key=lambda x: x.get("published", 0), reverse=True)
    os.makedirs("news", exist_ok=True)
    with open(NEWS_FILE, "w", encoding="utf-8") as f:
        json.dump(existing, f, ensure_ascii=False, indent=2)
    with open(SEEN_FILE, "w", encoding="utf-8") as f:
        json.dump(list(seen)[-3000:], f)
    print("Saved items:", len(existing))

    # Send notifications after saving, so a failure here never loses news.
    for entry in to_notify[:5]:
        send_notification(entry)
        time.sleep(1)


if __name__ == "__main__":
    main()
