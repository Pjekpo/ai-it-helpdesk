# Writes data/train.csv and data/val.csv: synthetic helpdesk tickets built from hand-written wordings and the knowledge base keywords. Run: python ml/make_dataset.py
import csv
import random
from pathlib import Path

SEED = 7
TRAIN_PER_PROBLEM = 140
VAL_PER_PROBLEM = 40
KB_PER_ARTICLE = 80
OUT = Path(__file__).parent / "data"
KB = Path(__file__).parent.parent / "knowledge-base"

# Each problem has three title wordings and three description wordings.
# Wordings 0 and 1 are used for training. Wording 2 is held back for validation, so validation tickets use phrasing the model never saw.
PROBLEMS = [
    ("ACCOUNT_ACCESS", ["Account locked", "Locked out of my account", "My login has been blocked"],
     ["It says your account has been locked when I try to sign in.",
      "I put the wrong password in too many times and now I am blocked from signing in.",
      "Sign-in refuses me with a message that the account is disabled until someone unlocks it."]),
    ("ACCOUNT_ACCESS", ["New phone, MFA not working", "Authenticator app stopped working", "Cannot approve sign-in prompt"],
     ["I got a new phone and the Authenticator app has nothing on it, so I cannot approve the sign-in.",
      "I reinstalled the Microsoft Authenticator app and now the verification code is not accepted.",
      "My old handset is gone and the multi-factor request goes nowhere, so I cannot get past the login."]),
    ("ACCOUNT_ACCESS", ["Forgot my password", "Password expired", "Need a password reset"],
     ["I cannot remember my password for Microsoft 365 and need it reset.",
      "My password has expired and the page will not let me choose a new one.",
      "Typing my password gives the wrong password error every time, please reset it."]),
    ("EMAIL", ["Mailbox full", "Cannot receive email, mailbox over limit", "Inbox storage warning"],
     ["Outlook says my mailbox is full and I am not getting any new messages.",
      "I went over the mailbox size limit and incoming mail is bouncing.",
      "A warning appeared that my email storage is almost used up."]),
    ("EMAIL", ["Email stuck in outbox", "Outlook will not send", "Undeliverable message"],
     ["My messages sit in the Outbox and never leave Outlook.",
      "I keep getting an undeliverable bounce when I email a customer with a big attachment.",
      "Outlook shows working offline and nothing I write gets sent."]),
    ("EMAIL", ["Outlook keeps asking for password", "Outlook says need password", "Outlook disconnected"],
     ["A sign-in box pops up in Outlook every few minutes even after I enter the right password.",
      "The bottom bar of Outlook says Need Password and the mail will not update.",
      "Outlook shows disconnected at the bottom while webmail works fine."]),
    ("EMAIL", ["Suspicious email, I clicked the link", "Phishing email received", "My account is sending spam"],
     ["I clicked a link in an email that looked like it came from the bank and typed my password.",
      "A strange email asked me to verify my login and I opened the attachment before I realised.",
      "Colleagues say they are getting odd emails from my address that I did not write."]),
    ("EMAIL", ["Cannot see shared mailbox", "Need access to the info@ mailbox", "Send as shared mailbox"],
     ["The shared mailbox info@ does not show up in my Outlook folder list.",
      "I get a permission error when I open the accounts shared inbox.",
      "I need to be able to send from the team shared address and the option is missing."]),
    ("NETWORK_VPN", ["Cannot connect to VPN", "VPN keeps dropping", "VPN error from home"],
     ["I am working from home and the VPN client fails to connect with an error.",
      "The VPN connects and then disconnects after a minute or two.",
      "Remote access to the office will not start and the client just spins."]),
    ("NETWORK_VPN", ["Shared drive not available on VPN", "Mapped drive red cross", "Cannot open network folder"],
     ["The VPN says connected but my mapped drives show a red cross.",
      "Windows cannot access the shared folder even though I am on the company VPN.",
      "I cannot reach the team files on the network drive from home."]),
    ("NETWORK_VPN", ["Wi-Fi connected but no internet", "No internet", "Network is down"],
     ["The laptop shows connected to Wi-Fi but no website will load.",
      "Everything says connected yet email and browsing do not work at all.",
      "The whole office seems to be offline and nobody can get online."]),
    ("PRINTING", ["Printer offline", "Cannot print", "Print job stuck"],
     ["The printer shows as Offline in Windows and nothing comes out.",
      "My document is stuck in the print queue and will not print.",
      "I press print and nothing happens, the queue just fills up."]),
    ("PRINTING", ["Add the office printer", "Need to install a printer", "Printer not in my list"],
     ["I have a new laptop and need the office printer set up on it.",
      "The printer on the first floor does not appear when I try to print.",
      "Please help me connect to the new printer and install the driver."]),
    ("HARDWARE", ["Laptop very slow", "Computer freezing", "Disk space low"],
     ["My laptop takes ages to start and programs keep freezing with not responding.",
      "Windows is warning me about low disk space and everything is slow.",
      "The machine hangs every few minutes and I cannot get any work done."]),
    ("HARDWARE", ["Lost my laptop", "Phone stolen", "Left my laptop on the train"],
     ["I think my work laptop was stolen from the car last night.",
      "I lost my work phone on the way home and it has company email on it.",
      "I left my bag with my laptop on the train and cannot find it."]),
    ("HARDWARE", ["Broken laptop screen", "Keyboard keys not working", "Laptop will not turn on"],
     ["I dropped the laptop and the screen is cracked.",
      "Some of the keys on my keyboard stopped responding.",
      "The laptop does not power on at all, the charger light is off."]),
    ("SOFTWARE", ["OneDrive not syncing", "Sync error red cross", "Files not updating"],
     ["OneDrive shows a red cross on my files and will not finish syncing.",
      "Changes I make on my laptop do not appear on my other computer.",
      "The sync icon has been going round for hours with processing changes."]),
    ("SOFTWARE", ["Need software installed", "Install Office on my PC", "Request a new program"],
     ["Please install Word and Excel on my computer, they are missing.",
      "I need a program for my work and I do not have admin rights to install it.",
      "Can you add a licence for the design application to my machine?"]),
    ("SOFTWARE", ["Microphone not working in Teams", "Cannot hear in meeting", "Camera black in Teams"],
     ["In Teams calls nobody can hear me even though my headset is plugged in.",
      "I joined the meeting and there is no sound from the other people.",
      "My camera shows a black picture whenever I join a video call."]),
    ("OTHER", ["Question about holiday allowance", "Need a new desk chair", "Building access card"],
     ["How many days of annual leave do I have left this year?",
      "My chair is broken and I would like a replacement for my desk.",
      "My door pass stopped working at the front entrance of the building."]),
    ("OTHER", ["Invoice copy needed", "Parking permit", "Change my job title"],
     ["Could someone send me a copy of last month's supplier invoice?",
      "I would like to apply for a parking space at the office.",
      "Please update my job title on the staff directory and my signature."]),
    ("OTHER", ["General question", "Meeting room booking", "Not sure who to ask"],
     ["I am not sure who handles this so I am asking here, can someone point me in the right direction?",
      "How do I book the large meeting room for a client visit next week?",
      "Hello, is anyone there? I have a quick question about the office."]),
]

OPENERS = ["", "", "Hi,", "Hello IT,", "Hi team,", "Good morning,", "Hello,"]
CONTEXT = ["", "", "", "This started this morning.", "It happened after the weekend.", "It was fine yesterday.",
           "I have tried restarting.", "Nothing has changed on my side.", "I am in the office today.",
           "I am working from home."]
CLOSERS = ["", "", "", "Thanks.", "Thank you.", "Please can you help.", "Can someone take a look?",
           "It is quite urgent.", "No rush.", "Many thanks, Sam."]


def typo(text: str, rng: random.Random) -> str:
    """Swap two neighbouring letters in a few words, as people do when typing fast."""
    words = text.split(" ")
    for i, word in enumerate(words):
        if len(word) > 4 and rng.random() < 0.04:
            j = rng.randrange(1, len(word) - 2)
            words[i] = word[:j] + word[j + 1] + word[j] + word[j + 2:]
    return " ".join(words)


def make_ticket(category: str, titles: list[str], details: list[str], rng: random.Random) -> list[str]:
    title = rng.choice(titles)
    body = " ".join(part for part in (rng.choice(OPENERS), rng.choice(details), rng.choice(CONTEXT),
                                      rng.choice(CLOSERS)) if part)
    if rng.random() < 0.3:
        title, body = title.lower(), body.lower()
    return [typo(title, rng), typo(body, rng), category]


def kb_articles() -> list[tuple[str, list[str], str]]:
    """Read the knowledge base: category, keywords and the symptom sentences of each article."""
    articles = []
    for path in sorted(KB.glob("*.md")):
        if path.name == "README.md":
            continue
        text = path.read_text(encoding="utf-8")
        head = text.split("---")[1]
        category = next(l.split(":", 1)[1].strip() for l in head.splitlines() if l.startswith("category:"))
        keywords = next(l.split(":", 1)[1] for l in head.splitlines() if l.startswith("keywords:"))
        symptoms = text.split("## Symptoms", 1)[1].split("##", 1)[0]
        sentences = [l.strip() for l in symptoms.splitlines() if l.strip() and not l.startswith("Usual priority")]
        articles.append((category, [k.strip() for k in keywords.split(",") if k.strip()], " ".join(sentences)))
    return articles


def make_kb_ticket(category: str, keywords: list[str], symptoms: str, rng: random.Random) -> list[str]:
    """A ticket worded from the article's own keywords and symptom sentence, like someone typing a few key words."""
    picked = rng.sample(keywords, k=min(len(keywords), rng.randint(1, 3)))
    title = rng.choice(picked).capitalize()
    parts = [rng.choice(OPENERS), ", ".join(picked) if rng.random() < 0.5 else symptoms, rng.choice(CONTEXT),
             rng.choice(CLOSERS)]
    return [typo(title, rng), typo(" ".join(p for p in parts if p), rng), category]


def write(name: str, rows: list[list[str]]) -> None:
    with open(OUT / name, "w", newline="", encoding="utf-8") as handle:
        writer = csv.writer(handle)
        writer.writerow(["title", "description", "category"])
        writer.writerows(rows)
    print(f"{name}: {len(rows)} tickets")


def main() -> None:
    rng = random.Random(SEED)
    OUT.mkdir(exist_ok=True)
    train, val = [], []
    for category, titles, details in PROBLEMS:
        for _ in range(TRAIN_PER_PROBLEM):
            train.append(make_ticket(category, titles[:2], details[:2], rng))
        for _ in range(VAL_PER_PROBLEM):
            val.append(make_ticket(category, titles[2:], details[2:], rng))
    for category, keywords, symptoms in kb_articles():
        for _ in range(KB_PER_ARTICLE):
            train.append(make_kb_ticket(category, keywords, symptoms, rng))
    rng.shuffle(train)
    rng.shuffle(val)
    write("train.csv", train)
    write("val.csv", val)


if __name__ == "__main__":
    main()
