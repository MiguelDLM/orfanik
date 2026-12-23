#include <stdint.h>

typedef void (*fa03_notify_fn)(const void *buf, uint32_t len);
#define FA03_NOTIFY ((fa03_notify_fn)0x01e1b664)

void mem_read_handler(uint8_t *pkt, uint32_t pkt_len) {
    if (pkt_len < 10) {
        return;
    }

    uint32_t addr = (uint32_t)pkt[4]
                  | ((uint32_t)pkt[5] << 8)
                  | ((uint32_t)pkt[6] << 16)
                  | ((uint32_t)pkt[7] << 24);
    uint32_t size = (uint32_t)pkt[8] | ((uint32_t)pkt[9] << 8);

    if (size == 0) {
        size = 1;
    }
    if (size > 240) {
        size = 240;
    }

    uint8_t *rsp = pkt + 16;
    uint32_t total = 4 + size;
    rsp[0] = (uint8_t)(total & 0xFF);
    rsp[1] = (uint8_t)((total >> 8) & 0xFF);
    rsp[2] = 0xF0;
    rsp[3] = 0x80;

    volatile const uint8_t *src = (volatile const uint8_t *)addr;
    for (uint32_t i = 0; i < size; i++) {
        rsp[4 + i] = src[i];
    }

    FA03_NOTIFY(rsp, total);
}
