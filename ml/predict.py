# Predicts the category of one ticket with the trained model. Run: python ml/predict.py "Printer offline" "Nothing prints since this morning"
import sys
from pathlib import Path

import ticket_model as tm

MODEL_PATH = Path(__file__).parent / "artifacts" / "category-model.pt"


def main() -> None:
    if len(sys.argv) != 3:
        sys.exit('Usage: python ml/predict.py "title" "description"')
    model = tm.load(MODEL_PATH)
    for category, probability in tm.predict(model, sys.argv[1], sys.argv[2])[:3]:
        print(f"{category:15s} {probability:.1%}")


if __name__ == "__main__":
    main()
