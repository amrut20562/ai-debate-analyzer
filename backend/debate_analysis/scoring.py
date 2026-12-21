import math

from backend.debate_analysis.ai_judge import evaluate_debate

METRICS = ("argument_quality", "logic", "relevance", "clarity", "persuasiveness")


def safe_float(value, default=5.0):
    try:
        number = float(value)
    except (TypeError, ValueError, OverflowError):
        return default
    return min(10.0, max(0.0, number)) if math.isfinite(number) else default


def score_speakers(features, transcript=None):
    """Only score speakers actually observed in the debate, in transcript order."""
    response = evaluate_debate(transcript) if transcript and features else {}
    result = response.copy() if isinstance(response, dict) else {}
    reported = result.get("speakers")
    reported = reported if isinstance(reported, dict) else {}
    scores = {}
    metrics = {}
    for speaker in features:
        raw = reported.get(speaker)
        raw = raw if isinstance(raw, dict) else {}
        metrics[speaker] = {key: safe_float(raw.get(key)) for key in METRICS}
        scores[speaker] = round(sum(metrics[speaker].values()) * 10 / len(METRICS), 2)

    result["speakers"] = metrics
    if not any(
        isinstance(reported.get(speaker), dict)
        and any(key in reported[speaker] for key in METRICS)
        for speaker in features
    ):
        result["unavailable"] = True
        result["judge_verdict"] = "AI evaluation unavailable"
        result["winner_reason"] = "AI evaluation unavailable"
        result["key_moments"] = ["No valid judge scores. Fallback scores applied."] if features else []
    result["winner"] = decide_winner(scores, result)
    return scores, result


def decide_winner(scores, ai_result=None):
    if ai_result:
        if ai_result.get("unavailable"):
            return None
        winner = ai_result.get("winner")
        if isinstance(winner, str) and winner in scores:
            return winner
    return max(scores, key=scores.get, default=None)
