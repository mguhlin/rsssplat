#!/usr/bin/env python3
"""Estimate an upfront app price from a proceeds target; excludes taxes/refunds."""
from decimal import Decimal,ROUND_CEILING
import argparse,json

def price_for_proceeds(proceeds,fee_percent):
 target=Decimal(proceeds);fee=Decimal(fee_percent)
 if not target.is_finite() or target<=0 or not fee.is_finite() or not 0<=fee<100:raise ValueError('Use positive proceeds and a fee from 0 up to, but not including, 100 percent.')
 return (target/(1-fee/100)).quantize(Decimal('0.01'),rounding=ROUND_CEILING)

def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('--proceeds',default='2.22');p.add_argument('--fee-percent',default='15');a=p.parse_args()
 price=price_for_proceeds(a.proceeds,a.fee_percent)
 print(json.dumps({'currency':'USD','target_proceeds':a.proceeds,'assumed_fee_percent':a.fee_percent,'proposed_price':str(price),'estimated_proceeds_before_taxes_refunds':str(price*(1-Decimal(a.fee_percent)/100)),'requires_play_console_fee_confirmation':True},indent=2))
if __name__=='__main__':main()
