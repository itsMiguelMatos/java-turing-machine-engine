sigma 01
gamma 01_
tapes 1
start q0
accept accept
reject reject
q0 0 q0 0 R
q0 1 q0 1 R
q0 _ carry _ L
carry 1 carry 0 L
carry 0 accept 1 S
carry _ accept 1 S
