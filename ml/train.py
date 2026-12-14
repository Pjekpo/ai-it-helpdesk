# Trains the ticket-category model on data/train.csv, scores it on data/val.csv and the hand-written data/holdout_tickets.csv, saves artifacts/category-model.pt. Run: python ml/train.py
import csv
import random
from collections import Counter
from pathlib import Path

import torch
from torch import nn

import ticket_model as tm

SEED = 7
EPOCHS = 12
BATCH_SIZE = 32
LEARNING_RATE = 0.01
HERE = Path(__file__).parent


def read(name: str) -> list[tuple[str, str, str]]:
    with open(HERE / "data" / name, encoding="utf-8", newline="") as handle:
        return [(r["title"], r["description"], r["category"]) for r in csv.DictReader(handle)]


def accuracy(model: tm.TicketClassifier, rows: list[tuple[str, str, str]]) -> tuple[float, Counter]:
    model.eval()
    wrong: Counter = Counter()
    right = 0
    with torch.no_grad():
        ids, offsets = tm.batch([(t, d) for t, d, _ in rows])
        guesses = model(ids, offsets).argmax(dim=1).tolist()
    for (_, _, truth), guess in zip(rows, guesses):
        if tm.CATEGORIES[guess] == truth:
            right += 1
        else:
            wrong[f"{truth} -> {tm.CATEGORIES[guess]}"] += 1
    return right / len(rows), wrong


def main() -> None:
    random.seed(SEED)
    torch.manual_seed(SEED)
    train, val, holdout = read("train.csv"), read("val.csv"), read("holdout_tickets.csv")
    model = tm.TicketClassifier()
    optimiser = torch.optim.Adam(model.parameters(), lr=LEARNING_RATE)
    loss_fn = nn.CrossEntropyLoss()
    for epoch in range(1, EPOCHS + 1):
        model.train()
        random.shuffle(train)
        total = 0.0
        for start in range(0, len(train), BATCH_SIZE):
            chunk = train[start:start + BATCH_SIZE]
            ids, offsets = tm.batch([(t, d) for t, d, _ in chunk])
            labels = torch.tensor([tm.CATEGORIES.index(c) for _, _, c in chunk])
            optimiser.zero_grad()
            loss = loss_fn(model(ids, offsets), labels)
            loss.backward()
            optimiser.step()
            total += loss.item() * len(chunk)
        val_acc, _ = accuracy(model, val)
        print(f"epoch {epoch:2d}  loss {total / len(train):.4f}  val accuracy {val_acc:.3f}")
    val_acc, val_wrong = accuracy(model, val)
    hold_acc, hold_wrong = accuracy(model, holdout)
    metrics = {"train_tickets": len(train), "validation_tickets": len(val), "holdout_tickets": len(holdout),
               "validation_accuracy": round(val_acc, 4), "holdout_accuracy": round(hold_acc, 4),
               "holdout_mistakes": dict(hold_wrong), "epochs": EPOCHS, "seed": SEED}
    tm.save(model, HERE / "artifacts" / "category-model.pt", metrics)
    print(f"validation accuracy {val_acc:.3f}, hand-written holdout accuracy {hold_acc:.3f}")
    for mistake, count in hold_wrong.most_common():
        print(f"  holdout mistake x{count}: {mistake}")


if __name__ == "__main__":
    main()
