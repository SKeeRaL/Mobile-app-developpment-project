#!/usr/bin/env python3
"""
SplitTrip reference implementation of the core logic (money, splits, balances, settle-up).

Purpose: an independent, readable oracle used to (a) generate docs/test-vectors/vectors.json and
(b) cross-check the Kotlin implementation in :core. The Kotlin code is the product; this file is not shipped.

Run:  python3 docs/reference/reference.py          -> rewrites docs/test-vectors/vectors.json
      python3 docs/reference/reference.py --check  -> exits non-zero if the file on disk differs

Conventions (see docs/SPEC.md section 4):
  * money is an int in minor units, never a float
  * ties are always broken by participant id, ascending (plain string comparison)
"""
import json
import random
import sys
from decimal import Decimal, ROUND_HALF_UP, getcontext
from pathlib import Path

getcontext().prec = 50

MINOR_UNITS = {"KRW": 0, "JPY": 0, "USD": 2, "EUR": 2, "GBP": 2, "CNY": 2}
OPTIMAL_MAX_N = 12


# ---------------------------------------------------------------- splitting
def largest_remainder(total, weights):
    """Distribute `total` (int >= 0) over `weights` ([(id, int >= 0)]) so the parts sum exactly to total.
    Base part = floor(total * w / W). The leftover units go one each to the largest remainders,
    ties broken by id ascending."""
    big_w = sum(w for _, w in weights)
    if big_w <= 0:
        raise ValueError("weights must sum to > 0")
    base, rem = {}, {}
    for pid, w in weights:
        q, r = divmod(total * w, big_w)
        base[pid], rem[pid] = q, r
    left = total - sum(base.values())
    for pid, _ in sorted(weights, key=lambda x: (-rem[x[0]], x[0]))[:left]:
        base[pid] += 1
    return base


def split_amount(total, mode, participants, inputs=None):
    """Return {participant_id: share_minor} in the expense currency.
    mode: EQUAL | EXACT | PERCENT | SHARES.  inputs: {id: int} (exact minor | basis points | share units)."""
    participants = sorted(participants)
    if not participants:
        raise ValueError("at least one participant")
    if mode == "EQUAL":
        return largest_remainder(total, [(p, 1) for p in participants])
    if inputs is None or set(inputs) != set(participants):
        raise ValueError("inputs must cover exactly the participants")
    if mode == "EXACT":
        if sum(inputs.values()) != total or any(v < 0 for v in inputs.values()):
            raise ValueError("exact shares must be >= 0 and sum to the total")
        return {p: inputs[p] for p in participants}
    if mode == "PERCENT":
        if sum(inputs.values()) != 10000 or any(v < 0 for v in inputs.values()):
            raise ValueError("percent (basis points) must be >= 0 and sum to 10000")
        return largest_remainder(total, [(p, inputs[p]) for p in participants])
    if mode == "SHARES":
        if any(v <= 0 for v in inputs.values()):
            raise ValueError("shares must be positive")
        return largest_remainder(total, [(p, inputs[p]) for p in participants])
    raise ValueError("unknown mode " + mode)


# --------------------------------------------------------------- conversion
def to_base_minor(amount_minor, currency, base, rate):
    """Convert minor units of `currency` to minor units of `base`. rate = units of base per 1 unit of currency
    (Decimal or str). HALF_UP on the final minor unit."""
    rate = Decimal(str(rate))
    major = Decimal(amount_minor) / (Decimal(10) ** MINOR_UNITS[currency])
    base_minor = (major * rate * (Decimal(10) ** MINOR_UNITS[base])).quantize(Decimal(1), rounding=ROUND_HALF_UP)
    return int(base_minor)


def expense_base_shares(expense, base):
    """Split one expense, convert its total to the trip base currency, then re-split the base total in
    proportion to the shares so that sum(base shares) == base total exactly."""
    shares = split_amount(expense["amountMinor"], expense["mode"], expense["participants"], expense.get("inputs"))
    base_total = to_base_minor(expense["amountMinor"], expense["currency"], base, expense.get("rate", "1"))
    weights = [(p, s) for p, s in sorted(shares.items())]
    if sum(s for _, s in weights) == 0:
        raise ValueError("expense has no positive share")
    return base_total, largest_remainder(base_total, weights), shares


# ------------------------------------------------------------------ balances
def balances(participants, expenses, payments, base):
    """net > 0: is owed money. net < 0: owes money. The sum of nets is always 0."""
    net = {p: 0 for p in participants}
    for e in expenses:
        base_total, base_shares, _ = expense_base_shares(e, base)
        net[e["paidBy"]] += base_total
        for p, s in base_shares.items():
            net[p] -= s
    for pay in payments:
        net[pay["from"]] += pay["amountMinor"]
        net[pay["to"]] -= pay["amountMinor"]
    assert sum(net.values()) == 0
    return net


def naive_transfer_count(expenses):
    """Payments needed if every expense were settled on its own: debtors (positive share, not the payer) per expense."""
    count = 0
    for e in expenses:
        shares = split_amount(e["amountMinor"], e["mode"], e["participants"], e.get("inputs"))
        count += sum(1 for p, s in shares.items() if s > 0 and p != e["paidBy"])
    return count


# ------------------------------------------------------------------- settle
def settle_greedy(net):
    """Repeatedly match the largest debtor with the largest creditor (ties: id ascending).
    Produces at most n_nonzero - 1 transfers. Returns [(from, to, amount)] sorted by (from, to)."""
    debtors = [[-v, p] for p, v in net.items() if v < 0]
    creditors = [[v, p] for p, v in net.items() if v > 0]
    out = []
    while debtors and creditors:
        debtors.sort(key=lambda x: (-x[0], x[1]))
        creditors.sort(key=lambda x: (-x[0], x[1]))
        d, c = debtors[0], creditors[0]
        amount = min(d[0], c[0])
        out.append((d[1], c[1], amount))
        d[0] -= amount
        c[0] -= amount
        debtors = [x for x in debtors if x[0] > 0]
        creditors = [x for x in creditors if x[0] > 0]
    return sorted(out, key=lambda t: (t[0], t[1]))


def settle_optimal(net):
    """Minimum number of transfers when n_nonzero <= OPTIMAL_MAX_N: partition the non-zero participants into the
    largest possible number of zero-sum groups, then settle each group greedily (k members -> k-1 transfers).
    Falls back to greedy above the limit. Deterministic: see docs/SPEC.md."""
    ids = sorted(p for p, v in net.items() if v != 0)
    n = len(ids)
    if n == 0:
        return []
    if n > OPTIMAL_MAX_N:
        return settle_greedy(net)
    vals = [net[p] for p in ids]
    full = (1 << n) - 1
    total = [0] * (full + 1)
    for mask in range(1, full + 1):
        low = (mask & -mask).bit_length() - 1
        total[mask] = total[mask & (mask - 1)] + vals[low]
    groups = {}   # zero-sum mask -> max number of zero-sum groups
    split_of = {}  # zero-sum mask -> chosen submask (or 0 if indivisible)
    for mask in range(1, full + 1):
        if total[mask] != 0:
            continue
        best, best_s = 1, 0
        lowbit = mask & -mask
        s = (mask - 1) & mask
        while s:
            if (s & lowbit) and total[s] == 0 and (mask ^ s) and total[mask ^ s] == 0:
                cand = groups[s] + groups[mask ^ s]
                if cand > best:
                    best, best_s = cand, s
            s = (s - 1) & mask
        groups[mask], split_of[mask] = best, best_s

    def collect(mask):
        s = split_of[mask]
        return [mask] if s == 0 else collect(s) + collect(mask ^ s)

    out = []
    for g in collect(full):
        members = {ids[i]: vals[i] for i in range(n) if g >> i & 1}
        out.extend(settle_greedy(members))
    return sorted(out, key=lambda t: (t[0], t[1]))


def brute_force_min_transfers(net):
    """Independent oracle: smallest number of transfers by exhaustive search over zero-sum partitions
    (small n only). Used to validate settle_optimal."""
    vals = [v for v in net.values() if v != 0]

    def best(vs):
        if not vs:
            return 0
        # try to cancel the first value against any subset of the rest that sums to its negative
        first, rest = vs[0], vs[1:]
        result = len(vs) - 1  # worst case: one group
        n = len(rest)
        for mask in range(1, 1 << n):
            subset_sum = sum(rest[i] for i in range(n) if mask >> i & 1)
            if first + subset_sum == 0:
                size = bin(mask).count("1") + 1
                remaining = [rest[i] for i in range(n) if not mask >> i & 1]
                result = min(result, (size - 1) + best(remaining))
        return result

    return best(vals)


# ------------------------------------------------------------------ vectors
def t(transfers):
    return [{"from": a, "to": b, "amountMinor": c} for a, b, c in transfers]


def build_vectors():
    v = {
        "version": 1,
        "notes": [
            "Generated by docs/reference/reference.py. Do not edit by hand; regenerate.",
            "Money is an integer in minor units. Participant ids sort as plain strings; ties break by id ascending.",
            "A Kotlin test must reproduce every expected value exactly, including the order of transfers (sorted by from, then to).",
        ],
        "minorUnits": MINOR_UNITS,
        "optimalMaxParticipants": OPTIMAL_MAX_N,
    }

    # -- split vectors
    split_cases = [
        ("equal_even", 30000, "EQUAL", ["p1", "p2", "p3"], None),
        ("equal_remainder_eur", 10000, "EQUAL", ["p1", "p2", "p3"], None),
        ("equal_one_unit_three_people", 1, "EQUAL", ["p1", "p2", "p3"], None),
        ("equal_krw_remainder", 100000, "EQUAL", ["p1", "p2", "p3"], None),
        ("equal_order_independent", 100, "EQUAL", ["p3", "p1", "p2"], None),
        ("percent_basis_points", 1000, "PERCENT", ["p1", "p2", "p3"], {"p1": 3333, "p2": 3333, "p3": 3334}),
        ("percent_zero_share", 5000, "PERCENT", ["p1", "p2", "p3"], {"p1": 5000, "p2": 5000, "p3": 0}),
        ("shares_1_2_2", 100000, "SHARES", ["p1", "p2", "p3"], {"p1": 1, "p2": 2, "p3": 2}),
        ("shares_remainder", 1000, "SHARES", ["p1", "p2", "p3"], {"p1": 1, "p2": 1, "p3": 1}),
        ("shares_uneven_remainder", 999, "SHARES", ["p1", "p2"], {"p1": 2, "p2": 1}),
        ("exact_valid", 9000, "EXACT", ["p1", "p2", "p3"], {"p1": 5000, "p2": 3000, "p3": 1000}),
        ("single_participant", 4242, "EQUAL", ["p1"], None),
    ]
    v["split"] = []
    for name, total, mode, parts, inputs in split_cases:
        v["split"].append({
            "name": name, "totalMinor": total, "mode": mode, "participants": parts, "inputs": inputs,
            "expectedShares": split_amount(total, mode, parts, inputs),
        })
    v["splitInvalid"] = [
        {"name": "exact_sum_mismatch", "totalMinor": 9000, "mode": "EXACT", "participants": ["p1", "p2"],
         "inputs": {"p1": 5000, "p2": 3000}},
        {"name": "percent_not_10000", "totalMinor": 1000, "mode": "PERCENT", "participants": ["p1", "p2"],
         "inputs": {"p1": 5000, "p2": 4000}},
        {"name": "shares_zero_weight", "totalMinor": 1000, "mode": "SHARES", "participants": ["p1", "p2"],
         "inputs": {"p1": 0, "p2": 1}},
        {"name": "no_participants", "totalMinor": 1000, "mode": "EQUAL", "participants": [], "inputs": None},
    ]

    # -- conversion vectors
    conv_cases = [
        (5000, "EUR", "KRW", "1500"), (1000, "KRW", "USD", "0.00071"), (12345, "USD", "USD", "1"),
        (2500, "EUR", "KRW", "1480.55"), (1, "KRW", "EUR", "0.00067"), (1999, "GBP", "JPY", "190.123"),
        (100, "USD", "KRW", "1333.5"), (50, "KRW", "KRW", "1"), (7, "KRW", "CNY", "0.005"),
    ]
    v["convert"] = [
        {"amountMinor": a, "currency": c, "base": b, "rate": r, "expectedBaseMinor": to_base_minor(a, c, b, r)}
        for a, c, b, r in conv_cases
    ]

    # -- scenarios (expenses -> nets -> transfers)
    def exp(i, title, amount, cur, paid_by, mode, parts, inputs=None, rate="1"):
        return {"id": i, "title": title, "amountMinor": amount, "currency": cur, "rate": rate, "paidBy": paid_by,
                "mode": mode, "participants": parts, "inputs": inputs}

    scenarios = [
        ("jeju_deck_example", "KRW", ["alice", "bob", "chloe"], [
            exp("e1", "Taxi", 30000, "KRW", "alice", "EQUAL", ["alice", "bob", "chloe"]),
            exp("e2", "Dinner", 60000, "KRW", "bob", "EQUAL", ["alice", "bob", "chloe"]),
            exp("e3", "Hotel", 120000, "KRW", "chloe", "EQUAL", ["alice", "bob", "chloe"]),
        ], []),
        ("jeju_partially_settled", "KRW", ["alice", "bob", "chloe"], [
            exp("e1", "Taxi", 30000, "KRW", "alice", "EQUAL", ["alice", "bob", "chloe"]),
            exp("e2", "Dinner", 60000, "KRW", "bob", "EQUAL", ["alice", "bob", "chloe"]),
            exp("e3", "Hotel", 120000, "KRW", "chloe", "EQUAL", ["alice", "bob", "chloe"]),
        ], [{"from": "alice", "to": "chloe", "amountMinor": 40000}]),
        ("paris_multi_currency", "EUR", ["lea", "min", "sam", "yuna"], [
            exp("e1", "Train", 8800, "EUR", "lea", "EQUAL", ["lea", "min", "sam", "yuna"]),
            exp("e2", "Dinner Seoul style", 180000, "KRW", "min", "SHARES", ["lea", "min", "sam", "yuna"],
                {"lea": 1, "min": 1, "sam": 2, "yuna": 2}, "0.00067"),
            exp("e3", "Museum", 6000, "EUR", "sam", "PERCENT", ["lea", "min", "sam"],
                {"lea": 4000, "min": 3000, "sam": 3000}),
            exp("e4", "Taxi", 4590, "EUR", "yuna", "EXACT", ["min", "yuna"], {"min": 2000, "yuna": 2590}),
        ], []),
        ("seoul_weekend_krw_with_usd", "KRW", ["a", "b", "c", "d", "e"], [
            exp("e1", "Airbnb", 45000, "USD", "a", "EQUAL", ["a", "b", "c", "d", "e"], None, "1333.5"),
            exp("e2", "BBQ", 187000, "KRW", "b", "EQUAL", ["a", "b", "c", "d", "e"]),
            exp("e3", "Soju", 23000, "KRW", "c", "EQUAL", ["b", "c", "d"]),
            exp("e4", "Cafe", 31500, "KRW", "d", "SHARES", ["a", "d", "e"], {"a": 1, "d": 1, "e": 3}),
            exp("e5", "Karaoke", 66000, "KRW", "e", "EQUAL", ["a", "b", "c", "d", "e"]),
        ], []),
        ("everyone_even", "KRW", ["a", "b"], [
            exp("e1", "Lunch A", 10000, "KRW", "a", "EQUAL", ["a", "b"]),
            exp("e2", "Lunch B", 10000, "KRW", "b", "EQUAL", ["a", "b"]),
        ], []),
    ]
    v["scenarios"] = []
    for name, base, parts, exps, pays in scenarios:
        net = balances(parts, exps, pays, base)
        v["scenarios"].append({
            "name": name, "baseCurrency": base, "participants": parts, "expenses": exps, "payments": pays,
            "expected": {
                "net": net,
                "naiveTransferCount": naive_transfer_count(exps),
                "greedyTransfers": t(settle_greedy(net)),
                "optimalTransfers": t(settle_optimal(net)),
            },
        })

    # -- pure settle vectors (net only)
    rng = random.Random(20261201)
    settle_cases = [
        ("two_people", {"a": 500, "b": -500}),
        ("already_settled", {"a": 0, "b": 0, "c": 0}),
        ("one_creditor_many_debtors", {"a": 90, "b": -30, "c": -30, "d": -30}),
        ("one_debtor_many_creditors", {"a": -90, "b": 30, "c": 30, "d": 30}),
        ("two_independent_pairs", {"a": 5, "b": -5, "c": 7, "d": -7}),
    ]
    # find a case where the greedy plan is strictly worse than the optimum (exists for 5+ people)
    found = None
    for _ in range(200000):
        n = rng.randint(5, 8)
        vals = [rng.randint(-9, 9) for _ in range(n - 1)]
        vals.append(-sum(vals))
        if vals[-1] == 0 or abs(vals[-1]) > 12:
            continue
        net = {chr(ord("a") + i): x for i, x in enumerate(vals)}
        g, o = settle_greedy(net), settle_optimal(net)
        if len(g) > len(o) and len(o) == brute_force_min_transfers(net):
            found = net
            break
    assert found is not None, "no greedy-suboptimal example found"
    settle_cases.append(("greedy_is_not_optimal", found))
    for i in range(6):
        n = rng.randint(4, 9)
        vals = [rng.randint(-40, 40) * 100 for _ in range(n - 1)]
        vals.append(-sum(vals))
        settle_cases.append((f"random_{i + 1}", {f"p{j + 1:02d}": x for j, x in enumerate(vals)}))
    v["settle"] = []
    for name, net in settle_cases:
        assert sum(net.values()) == 0
        g, o = settle_greedy(net), settle_optimal(net)
        assert len(o) == brute_force_min_transfers(net), name
        assert len(g) <= max(0, sum(1 for x in net.values() if x) - 1)
        v["settle"].append({
            "name": name, "net": net, "expectedGreedy": t(g), "expectedOptimal": t(o),
            "greedyCount": len(g), "optimalCount": len(o),
        })
    return v


def main():
    root = Path(__file__).resolve().parents[2]
    out = root / "docs" / "test-vectors" / "vectors.json"
    text = json.dumps(build_vectors(), indent=2, ensure_ascii=False, sort_keys=False) + "\n"
    if "--check" in sys.argv:
        if not out.exists() or out.read_text(encoding="utf-8") != text:
            print("vectors.json is out of date; run: python3 docs/reference/reference.py")
            sys.exit(1)
        print("vectors.json is up to date")
        return
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text(text, encoding="utf-8")
    print("wrote", out)


if __name__ == "__main__":
    main()
