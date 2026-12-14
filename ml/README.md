# Ticket category model (PyTorch)

A small PyTorch classifier that reads a ticket's title and description and predicts its category: `ACCOUNT_ACCESS`, `EMAIL`, `NETWORK_VPN`, `PRINTING`, `HARDWARE`, `SOFTWARE` or `OTHER`.

In the helpdesk the category is normally set by the AI triage in the API (Azure OpenAI plus the knowledge base). This model is the comparison: it runs locally in milliseconds, costs nothing per ticket and needs no network, but it only knows the categories it was trained on and does not write a fix.

## How it works

1. Each ticket becomes words plus pairs of neighbouring words (`printer_offline`).
2. Each one is hashed with `crc32` into one of 8,192 buckets.
3. An `EmbeddingBag` (32 dimensions, mean) and one linear layer turn the buckets into seven scores.
4. Cross-entropy loss, Adam, 12 epochs. Training takes a few seconds on a CPU.

## Results

There are no real tickets for this project, so the training data is synthetic. Treat the numbers as a demonstration of the method, not as a measure of production accuracy.

| Test | Tickets | Accuracy |
|---|---|---|
| Validation: wordings the model never saw in training | 880 | 89% |
| Hand-written holdout, `data/holdout_tickets.csv`, written separately from the training data | 56 | 79% |

The holdout set is small, so one ticket moves the figure by about 2 points. The training data was extended once after a first holdout run scored 73%: knowledge base keywords were added as training tickets. The holdout tickets were not used for training or tuning after that. The exact figures are in `artifacts/category-model.metrics.json`.

The mistakes are mostly `OTHER` tickets that look like something else, and network tickets that are read as hardware faults.

## Files

| File | What it does |
|---|---|
| `make_dataset.py` | Writes `data/train.csv` and `data/val.csv` from hand-written wordings and the knowledge base keywords |
| `train.py` | Trains, scores and saves `artifacts/category-model.pt` |
| `predict.py` | Predicts one ticket: `python ml/predict.py "Printer offline" "Nothing prints"` |
| `ticket_model.py` | The model, the feature hashing and save and load |
| `data/holdout_tickets.csv` | 56 hand-written tickets used only for the final score |
| `tests/` | pytest tests |

## Run it

```
pip install -r ml/requirements.txt
python ml/make_dataset.py
python ml/train.py
python ml/predict.py "Clicked a link in a strange email" "I entered my password on a page I did not trust"
python -m pytest ml/tests
```
