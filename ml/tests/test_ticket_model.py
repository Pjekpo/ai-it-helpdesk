# Tests for the ticket-category model. Run: python -m pytest ml/tests
import csv
import sys
from pathlib import Path

import pytest
import torch

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import ticket_model as tm  # noqa: E402

ARTIFACT = Path(__file__).resolve().parents[1] / "artifacts" / "category-model.pt"
HOLDOUT = Path(__file__).resolve().parents[1] / "data" / "holdout_tickets.csv"


def test_tokens_are_lowercase_words_and_word_pairs():
    assert tm.tokenize("Printer OFFLINE", "now") == [
        "printer", "offline", "printer", "offline", "now", "printer_offline", "offline_printer",
        "printer_offline", "offline_now"]


def test_feature_ids_are_stable_and_inside_the_bucket_range():
    ids = tm.feature_ids("VPN down", "cannot connect")
    assert ids == tm.feature_ids("VPN down", "cannot connect")
    assert ids and all(0 <= i < tm.BUCKETS for i in ids)


def test_empty_ticket_still_gives_one_feature():
    assert tm.feature_ids("", "") == [0]


def test_batch_offsets_mark_where_each_ticket_starts():
    ids, offsets = tm.batch([("a", "b"), ("c", "d e")])
    assert offsets[0].item() == 0
    assert offsets[1].item() == len(tm.feature_ids("a", "b"))
    assert len(ids) == len(tm.feature_ids("a", "b")) + len(tm.feature_ids("c", "d e"))


def test_untrained_model_gives_one_score_per_category():
    out = tm.TicketClassifier()(*tm.batch([("x", "y")]))
    assert out.shape == (1, len(tm.CATEGORIES))


def test_save_and_load_give_the_same_answers(tmp_path):
    torch.manual_seed(1)
    model = tm.TicketClassifier().eval()
    path = tmp_path / "m.pt"
    tm.save(model, path, {"note": "test"})
    again = tm.load(path)
    assert tm.predict(model, "t", "d") == tm.predict(again, "t", "d")
    assert path.with_suffix(".metrics.json").exists()


def test_load_refuses_a_model_trained_with_other_settings(tmp_path):
    path = tmp_path / "m.pt"
    torch.save({"state": {}, "categories": ["A"], "buckets": tm.BUCKETS, "dim": tm.EMBEDDING_DIM}, path)
    with pytest.raises(ValueError):
        tm.load(path)


@pytest.mark.skipif(not ARTIFACT.exists(), reason="model not trained yet")
class TestTrainedModel:
    def test_probabilities_add_up_to_one_and_are_sorted(self):
        result = tm.predict(tm.load(ARTIFACT), "Printer offline", "Nothing prints")
        probs = [p for _, p in result]
        assert sum(probs) == pytest.approx(1.0, abs=1e-4)
        assert probs == sorted(probs, reverse=True)

    @pytest.mark.parametrize("title,description,expected", [
        ("Printer offline", "The printer shows offline and nothing prints", "PRINTING"),
        ("Locked out", "My account has been locked after too many wrong passwords", "ACCOUNT_ACCESS"),
        ("VPN will not connect", "I am at home and the VPN gives an error", "NETWORK_VPN"),
        ("Mailbox full", "Outlook says my mailbox is over the size limit", "EMAIL"),
    ])
    def test_clear_tickets_get_the_obvious_category(self, title, description, expected):
        assert tm.predict(tm.load(ARTIFACT), title, description)[0][0] == expected

    def test_accuracy_on_hand_written_tickets_stays_above_70_percent(self):
        model = tm.load(ARTIFACT)
        with open(HOLDOUT, encoding="utf-8", newline="") as handle:
            rows = list(csv.DictReader(handle))
        right = sum(tm.predict(model, r["title"], r["description"])[0][0] == r["category"] for r in rows)
        assert right / len(rows) >= 0.70
