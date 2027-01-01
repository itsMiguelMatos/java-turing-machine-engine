sigma 01
gamma 01_
# Accept binary palindromes, including the empty string.
# Erase matching outer symbols and repeat.
q0 _ accept _ S
q0 0 seek0 _ R
q0 1 seek1 _ R
seek0 0 seek0 0 R
seek0 1 seek0 1 R
seek0 _ match0 _ L
seek1 0 seek1 0 R
seek1 1 seek1 1 R
seek1 _ match1 _ L
match0 _ accept _ S
match0 0 back _ L
match0 1 reject 1 S
match1 _ accept _ S
match1 1 back _ L
match1 0 reject 0 S
back 0 back 0 L
back 1 back 1 L
back _ q0 _ R
