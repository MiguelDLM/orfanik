#include <stdint.h>

typedef void (*fa03_notify_fn)(const void *buf, uint32_t len);
typedef void (*adc_sample_fn)(uint32_t ch);
typedef void (*led_refresh_fn)(uint32_t arg);
typedef void (*clock_mode_fn)(void);
#define FA03_NOTIFY ((fa03_notify_fn)0x01e1b664)
#define ADC_SAMPLE  ((adc_sample_fn)0x01e1d510)
#define ADC_CON     (*(volatile uint32_t *)0x001e3100u)
#define ADC_RES     (*(volatile uint32_t *)0x001e3104u)
#define LED_REFRESH ((led_refresh_fn)0x01e119a8)
#define CLOCK_INIT  ((clock_mode_fn)0x01e11af4)
#define STATE_BASE  ((volatile uint8_t *)0x00008100u)
#define FRAMEBUF    ((volatile uint8_t *)0x0000a2f8u)
#define DISP_ON_REG (*(volatile uint8_t *)0x00004139u)

static void render_mcu_fx(uint8_t fx_id) {
    DISP_ON_REG = 1;
    if (fx_id == 0) {
        STATE_BASE[34] = 2;
        LED_REFRESH(0);
        return;
    }
    STATE_BASE[34] = 1; /* DIY static framebuffer mode */
    for (uint32_t y = 0; y < 16; y++) {
        for (uint32_t x = 0; x < 32; x++) {
            uint32_t idx = (y * 32 + x) * 3;
            uint8_t r = 0, g = 0, b = 0;
            if (fx_id == 1) {
                uint32_t p = (x * 6) & 0xFF;
                if (p < 85) { r = (uint8_t)(255 - p * 3); g = (uint8_t)(p * 3); }
                else if (p < 170) { p -= 85; g = (uint8_t)(255 - p * 3); b = (uint8_t)(p * 3); }
                else { p -= 170; b = (uint8_t)(255 - p * 3); r = (uint8_t)(p * 3); }
            } else if (fx_id == 2) {
                if (((x * 7 + y) % 5) == 0) { r = 0; g = (uint8_t)(60 + y * 12); b = (uint8_t)(y * 8); }
            } else if (fx_id == 3) {
                r = 255;
                g = (uint8_t)((15 - y) * 14);
                b = (y < 4) ? 60 : 0;
            } else {
                /* Cyan/White radial pulse */
                uint32_t dx = x > 15 ? x - 16 : 15 - x;
                uint32_t dy = y > 7 ? y - 8 : 7 - y;
                if (dx + dy * 2 < 10) { r = 180; g = 255; b = 255; }
                else { r = 0; g = 80; b = 160; }
            }
            FRAMEBUF[idx] = r;
            FRAMEBUF[idx + 1] = g;
            FRAMEBUF[idx + 2] = b;
        }
    }
    LED_REFRESH(0);
}

void button_next_anim(void) {
    DISP_ON_REG = 1;
    uint8_t cur_mode = STATE_BASE[34];
    int32_t cur_slot = (cur_mode == 2) ? (int32_t)STATE_BASE[457] : -1;

    for (int32_t s = cur_slot + 1; s < 5; s++) {
        if (STATE_BASE[0x2DF8u + (uint32_t)s] != 0xFFu) {
            STATE_BASE[457] = (uint8_t)s;
            STATE_BASE[34] = 2;
            STATE_BASE[248] = 0;
            STATE_BASE[244] = 0;
            STATE_BASE[32] = 0;
            LED_REFRESH(0);
            return;
        }
    }

    if (cur_mode == 2) {
        STATE_BASE[34] = 0;
        STATE_BASE[32] = 13;
        CLOCK_INIT();
    } else {
        uint8_t target = 0;
        for (uint32_t s = 0; s < 5; s++) {
            if (STATE_BASE[0x2DF8u + s] != 0xFFu) {
                target = (uint8_t)s;
                break;
            }
        }
        STATE_BASE[457] = target;
        STATE_BASE[34] = 2;
        STATE_BASE[248] = 0;
        STATE_BASE[244] = 0;
        STATE_BASE[32] = 0;
        LED_REFRESH(0);
    }
}

static uint32_t read_adc_avg8(uint32_t ch) {
    ADC_SAMPLE(ch);
    uint32_t sum = 0;
    for (uint32_t i = 0; i < 8; i++) {
        uint32_t lim = 100000u;
        while (((ADC_CON & 0x80u) == 0u) && (--lim > 0u)) {}
        sum += (ADC_RES & 0x3FFu);
        ADC_CON |= 0x40u;
    }
    return sum;
}

void custom_cmd_handler(uint8_t *pkt, uint32_t pkt_len, uint32_t cmd16) {
    uint8_t *rsp = pkt + 16;

    if (cmd16 == 0x80F0u) {
        if (pkt_len < 10) return;
        uint32_t addr = (uint32_t)pkt[4]
                      | ((uint32_t)pkt[5] << 8)
                      | ((uint32_t)pkt[6] << 16)
                      | ((uint32_t)pkt[7] << 24);
        uint32_t size = (uint32_t)pkt[8] | ((uint32_t)pkt[9] << 8);
        if (size == 0) size = 1;
        if (size > 240) size = 240;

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
        return;
    }

    if (cmd16 == 0x81F0u) {
        if (pkt_len < 9) return;
        uint32_t addr = (uint32_t)pkt[4]
                      | ((uint32_t)pkt[5] << 8)
                      | ((uint32_t)pkt[6] << 16)
                      | ((uint32_t)pkt[7] << 24);
        uint32_t size = pkt_len - 8;
        if (size > 240) size = 240;

        uint32_t written = 0;
        if (addr < 0x00020000u && (addr + size) <= 0x00020000u) {
            volatile uint8_t *dst = (volatile uint8_t *)addr;
            for (uint32_t i = 0; i < size; i++) {
                dst[i] = pkt[8 + i];
            }
            written = size;
        }
        rsp[0] = 6;
        rsp[1] = 0;
        rsp[2] = 0xF0;
        rsp[3] = 0x81;
        rsp[4] = (uint8_t)(written & 0xFF);
        rsp[5] = (uint8_t)((written >> 8) & 0xFF);
        FA03_NOTIFY(rsp, 6);
        return;
    }

    if (cmd16 == 0x82F0u) {
        uint32_t ch = (pkt_len >= 5) ? (((uint32_t)pkt[4] << 20) | 0x0Fu) : 0x0050000Fu;
        uint32_t sum_vbat = read_adc_avg8(ch);
        uint32_t sum_vbg  = read_adc_avg8(0x0000000Fu);
        uint32_t vbat = (sum_vbg > 0u) ? ((sum_vbat * 1180u) / sum_vbg) : 0u;
        rsp[0] = 12;
        rsp[1] = 0;
        rsp[2] = 0xF0;
        rsp[3] = 0x82;
        rsp[4] = 3;
        rsp[5] = 0;
        rsp[6] = STATE_BASE[31];
        rsp[7] = STATE_BASE[232];
        rsp[8] = STATE_BASE[34];
        rsp[9] = STATE_BASE[457];
        rsp[10] = (uint8_t)(vbat & 0xFF);
        rsp[11] = (uint8_t)((vbat >> 8) & 0xFF);
        FA03_NOTIFY(rsp, 12);
        return;
    }

    if (cmd16 == 0x83F0u) {
        uint8_t fx = (pkt_len >= 5) ? pkt[4] : 1;
        render_mcu_fx(fx);
        rsp[0] = 5;
        rsp[1] = 0;
        rsp[2] = 0xF0;
        rsp[3] = 0x83;
        rsp[4] = fx;
        FA03_NOTIFY(rsp, 5);
    }
}
