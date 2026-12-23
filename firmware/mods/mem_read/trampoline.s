    .section .text.entry, "ax", @progbits
    .global _start
_start:
    /* At 0x01e17432: r2 = cmd16, r0 = pkt_len, r11 = 0x4e94 */
    r1 = 0xF004
    if (r2 == r1) goto target_f004
    r1 += 1
    if (r2 == r1) goto target_f005
    r1 = 0x80F0
    if (r2 != r1) goto target_exit

    /* cmd16 == 0x80F0: call mem_read_handler(pkt=r11, pkt_len=r0) */
    r1 = r0
    r0 = r11
    call mem_read_handler
    goto target_exit
