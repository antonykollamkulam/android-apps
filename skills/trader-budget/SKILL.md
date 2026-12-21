---
name: trader-budget
description: >-
  Use when sizing a stock trade into whole shares from the desk budget, max loss
  per trade (including brokerage, taxes, and slippage), position cap, and cash
  buffer after planning the exit.
---
# Trader Budget Manager (`trader-budget`)

Size a planned trade to whole shares from the desk ledger or account budget and maximum loss per trade before running the final risk gate.

## Sizing formula
Compute whole shares as the smallest of four limits:
1. **Max loss per trade**: `floor((risk_budget - fixed_round_trip_cost) / (|entry - stop| + variable_cost_and_slippage_per_share))`
2. **Position cap**: `floor((capital_ceiling * max_position_pct) / entry)`
3. **Max order value**: `floor(max_order_value / entry)`
4. **Available cash after buffer**: `floor((available_cash - cash_buffer) / entry)`

## Steps
1. Read the trade plan (`entry`, `stop`, `target`, `flat_by`) from `trader-exit` and the active risk/budget configuration from the desk ledger.
2. If a fresh quote is higher than the planned entry, measure risk from the higher price so risk is never understated.
3. Calculate the share count under all four limits, identify which limit bound the size, and compute the exact rupee/dollar risk at the stop including full transaction costs and slippage.
4. Refuse the order (0 shares) if a single share exceeds the max loss per trade, if `reward:risk` falls below the minimum, or if the stop/target is invalid.
5. Write the proposed order ticket and hand off to `trader-risk`.

## Guardrails
- Size strictly from the approved desk ledger/budget, never from margin or leverage.
- Never shrink a stop distance to squeeze in more shares, and never place an order.
