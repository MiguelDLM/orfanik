    .section .text.entry, "ax", @progbits
    .global _start
_start:
    /* Fixed 2-entry jump table at 0x01e25120 and 0x01e25124 */
    goto fa02_entry
    goto button_entry

fa02_entry:
    /* At 0x01e17432: r2 = cmd16, r0 = pkt_len, r11 = 0x4e94 */
    r1 = 0xF004
    if (r2 == r1) goto target_f004
    r1 += 1
    if (r2 == r1) goto target_f005

    r1 = 0x80F0
    if (r2 == r1) goto call_mod
    r1 = 0x81F0
    if (r2 == r1) goto call_mod
    r1 = 0x82F0
    if (r2 == r1) goto call_mod
    r1 = 0x83F0
    if (r2 != r1) goto target_exit

call_mod:
    r1 = r0
    r0 = r11
    call custom_cmd_handler
    goto target_exit

button_entry:
    /* At 0x01e1ac7a: short-click handler */
    call button_next_anim
    goto target_btn_exit
