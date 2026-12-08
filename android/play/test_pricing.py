import unittest
from decimal import Decimal
from pricing import price_for_proceeds

class PricingTests(unittest.TestCase):
 def test_requested_proceeds(self):
  self.assertEqual(price_for_proceeds('2.22','15'),Decimal('2.62'))
  self.assertEqual(price_for_proceeds('2.22','25'),Decimal('2.96'))
  self.assertEqual(price_for_proceeds('2.22','30'),Decimal('3.18'))
  self.assertEqual(price_for_proceeds('2.22','0'),Decimal('2.22'))
 def test_price_is_lowest_cent_reaching_target_before_tax(self):
  for target in ['0.01','0.99','2.22','10.00','99.99']:
   for fee in ['0','5','15','25','30','99']:
    price=price_for_proceeds(target,fee);fraction=1-Decimal(fee)/100
    self.assertGreaterEqual(price*fraction,Decimal(target))
    self.assertLess((price-Decimal('0.01'))*fraction,Decimal(target))
 def test_invalid_values_are_rejected(self):
  for target,fee in [('0','15'),('-1','15'),('NaN','15'),('2.22','100'),('2.22','-1'),('2.22','Infinity')]:
   with self.assertRaises(ValueError):price_for_proceeds(target,fee)
if __name__=='__main__':unittest.main()
