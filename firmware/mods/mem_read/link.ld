ENTRY(_start)
SECTIONS
{
    . = 0x01e24fa4;
    .text : {
        *(.text.entry)
        *(.text*)
        *(.rodata*)
    }
}
