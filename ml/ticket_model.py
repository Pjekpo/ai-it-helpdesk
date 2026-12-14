# The PyTorch ticket-category model: hashed word and word-pair features into an EmbeddingBag and one linear layer.
# Imported by train.py and predict.py. Not run on its own.
import json
import re
import zlib
from pathlib import Path

import torch
from torch import nn

CATEGORIES = ["ACCOUNT_ACCESS", "EMAIL", "NETWORK_VPN", "PRINTING", "HARDWARE", "SOFTWARE", "OTHER"]
BUCKETS = 8192
EMBEDDING_DIM = 32
_WORD = re.compile(r"[a-z0-9]+")


def tokenize(title: str, description: str) -> list[str]:
    """Lowercase words from the title and the description, plus every pair of neighbouring words."""
    words = _WORD.findall(f"{title} {title} {description}".lower())
    return words + [f"{a}_{b}" for a, b in zip(words, words[1:])]


def feature_ids(title: str, description: str) -> list[int]:
    """Turn tokens into bucket numbers with crc32, which gives the same answer on every machine."""
    return [zlib.crc32(token.encode("utf-8")) % BUCKETS for token in tokenize(title, description)] or [0]


class TicketClassifier(nn.Module):
    def __init__(self, buckets: int = BUCKETS, dim: int = EMBEDDING_DIM, classes: int = len(CATEGORIES)):
        super().__init__()
        self.embedding = nn.EmbeddingBag(buckets, dim, mode="mean")
        self.dropout = nn.Dropout(0.2)
        self.output = nn.Linear(dim, classes)

    def forward(self, ids: torch.Tensor, offsets: torch.Tensor) -> torch.Tensor:
        return self.output(self.dropout(self.embedding(ids, offsets)))


def batch(rows: list[tuple[str, str]]) -> tuple[torch.Tensor, torch.Tensor]:
    """Pack several tickets into the flat ids plus offsets form that EmbeddingBag expects."""
    ids: list[int] = []
    offsets: list[int] = []
    for title, description in rows:
        offsets.append(len(ids))
        ids.extend(feature_ids(title, description))
    return torch.tensor(ids, dtype=torch.long), torch.tensor(offsets, dtype=torch.long)


def save(model: TicketClassifier, path: Path, metrics: dict) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    torch.save({"state": model.state_dict(), "categories": CATEGORIES, "buckets": BUCKETS,
                "dim": EMBEDDING_DIM}, path)
    path.with_suffix(".metrics.json").write_text(json.dumps(metrics, indent=2) + "\n", encoding="utf-8")


def load(path: Path) -> TicketClassifier:
    data = torch.load(path, map_location="cpu", weights_only=True)
    if data["categories"] != CATEGORIES or data["buckets"] != BUCKETS or data["dim"] != EMBEDDING_DIM:
        raise ValueError("The saved model was trained with different settings. Run train.py again.")
    model = TicketClassifier()
    model.load_state_dict(data["state"])
    model.eval()
    return model


def predict(model: TicketClassifier, title: str, description: str) -> list[tuple[str, float]]:
    """Return every category with its probability, best first."""
    with torch.no_grad():
        ids, offsets = batch([(title, description)])
        probs = torch.softmax(model(ids, offsets), dim=1)[0].tolist()
    return sorted(zip(CATEGORIES, probs), key=lambda pair: pair[1], reverse=True)
