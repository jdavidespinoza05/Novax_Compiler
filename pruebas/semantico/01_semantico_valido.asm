.DATA
edad: .WORD 0
promedio: .REAL 0
activo: .WORD 0
contador: .WORD 0
resultado: .REAL 0
__T1: .WORD 0
.CODE
MAIN:
MOV edad, 20
MOV promedio, 85.5
MOV activo, true
LOAD R1, edad
ADD R1, 1
STORE __T1, R1
MOV contador, __T1
MOV resultado, promedio
JZ activo, L2_IF
PRINT "Datos semanticamente validos"
JMP L1_IF
L2_IF:
L1_IF:
HALT
