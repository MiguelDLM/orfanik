ENTRY(_start)
SECTIONS
{
    . = 0x01e25120;
    .text : {
        *(.text.entry)
        *(.text*)
        *(.rodata*)
    }
}
