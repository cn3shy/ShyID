<script setup lang="ts">
import { nextTick, onMounted, ref, watch } from 'vue'

const props = withDefaults(defineProps<{
  modelValue: string
  disabled?: boolean
  autofocus?: boolean
  length?: number
}>(), {
  disabled: false,
  autofocus: false,
  length: 6,
})

const emit = defineEmits<{
  'update:modelValue': [value: string]
  complete: [value: string]
}>()

const container = ref<HTMLDivElement | null>(null)
const digits = ref<string[]>(blankDigits())
let completedValue = ''

function blankDigits(): string[] {
  return Array.from({ length: props.length }, () => '')
}

function normalize(value: string | null | undefined): string {
  return (value ?? '').replace(/\D/g, '').slice(0, props.length)
}

function focusCell(index: number): void {
  const target = container.value?.querySelectorAll<HTMLInputElement>('input')[index]
  if (!target) {
    return
  }
  void nextTick(() => {
    target.focus()
    target.select()
  })
}

function focusFirst(): void {
  focusCell(0)
}

function clear(): void {
  digits.value = blankDigits()
  completedValue = ''
  emit('update:modelValue', '')
  focusFirst()
}

function emitValue(): void {
  const value = digits.value.join('')
  emit('update:modelValue', value)
  if (value.length === props.length) {
    if (completedValue !== value) {
      completedValue = value
      emit('complete', value)
    }
    return
  }
  completedValue = ''
}

function fillFrom(start: number, value: string): number {
  let cursor = start
  for (const digit of value) {
    if (cursor >= props.length) {
      break
    }
    digits.value[cursor] = digit
    cursor += 1
  }
  return cursor
}

function handleInput(index: number, event: Event): void {
  if (props.disabled) {
    return
  }
  const input = event.target as HTMLInputElement
  const value = normalize(input.value)
  if (!value) {
    digits.value[index] = ''
    input.value = ''
    emitValue()
    return
  }
  if (value.length > 1) {
    const start = value.length >= props.length ? 0 : index
    const next = fillFrom(start, value)
    emitValue()
    focusCell(Math.min(next, props.length - 1))
    return
  }
  digits.value[index] = value
  input.value = value
  emitValue()
  if (index < props.length - 1) {
    focusCell(index + 1)
  }
}

function handleFocus(index: number, event: FocusEvent): void {
  if (props.disabled) {
    return
  }
  const firstEmpty = digits.value.findIndex((digit) => !digit)
  if (firstEmpty !== -1 && index > firstEmpty) {
    focusCell(firstEmpty)
    return
  }
  const input = event.target as HTMLInputElement
  input.select()
}

function handleKeydown(index: number, event: KeyboardEvent): void {
  if (props.disabled) {
    return
  }
  if (event.key === 'Backspace') {
    event.preventDefault()
    if (digits.value[index]) {
      digits.value[index] = ''
      emitValue()
      focusCell(index)
      return
    }
    if (index > 0) {
      digits.value[index - 1] = ''
      emitValue()
      focusCell(index - 1)
    }
    return
  }
  if (event.key === 'Delete') {
    event.preventDefault()
    digits.value[index] = ''
    emitValue()
    return
  }
  if (event.key === 'ArrowLeft' && index > 0) {
    event.preventDefault()
    focusCell(index - 1)
  } else if (event.key === 'ArrowRight' && index < props.length - 1) {
    event.preventDefault()
    focusCell(index + 1)
  }
}

function handlePaste(event: ClipboardEvent): void {
  if (props.disabled) {
    return
  }
  event.preventDefault()
  const value = normalize(event.clipboardData?.getData('text'))
  if (!value) {
    return
  }
  const target = event.target as HTMLInputElement | null
  const targetIndex = Number(target?.dataset.index ?? 0)
  const start = value.length >= props.length ? 0 : targetIndex
  const next = fillFrom(start, value)
  emitValue()
  focusCell(Math.min(next, props.length - 1))
}

function handleCopy(event: ClipboardEvent): void {
  const value = digits.value.join('')
  if (value.length !== props.length) {
    return
  }
  event.preventDefault()
  event.clipboardData?.setData('text/plain', value)
  if (!event.clipboardData && navigator.clipboard) {
    void navigator.clipboard.writeText(value).catch(() => undefined)
  }
}

watch(() => props.modelValue, (value) => {
  const normalized = normalize(value)
  if (normalized === digits.value.join('')) {
    return
  }
  digits.value = Array.from({ length: props.length }, (_, index) => normalized[index] ?? '')
  if (normalized.length !== props.length) {
    completedValue = ''
  }
})

onMounted(() => {
  if (props.autofocus && !props.disabled) {
    focusFirst()
  }
})

defineExpose({ focusFirst, clear })
</script>

<template>
  <div
    ref="container"
    class="otp-input"
    :class="{ 'is-disabled': disabled }"
    @copy="handleCopy"
    @paste="handlePaste"
  >
    <input
      v-for="(_, index) in digits"
      :key="index"
      class="otp-cell"
      type="text"
      inputmode="numeric"
      :autocomplete="index === 0 ? 'one-time-code' : 'off'"
      :maxlength="index === 0 ? length : 1"
      :value="digits[index]"
      :disabled="disabled"
      :data-index="index"
      :aria-label="`第 ${index + 1} 位验证码`"
      @input="handleInput(index, $event)"
      @focus="handleFocus(index, $event)"
      @keydown="handleKeydown(index, $event)"
    />
  </div>
</template>

<style scoped>
.otp-input {
  display: flex;
  align-items: center;
  gap: var(--space-2);
}

.otp-cell {
  width: 44px;
  height: 48px;
  padding: 0;
  border: 1px solid var(--color-line-strong);
  border-radius: var(--radius-control);
  background: var(--color-surface);
  color: var(--color-ink);
  font: 600 20px/1 ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  text-align: center;
  caret-color: var(--color-rose);
  transition: border-color 0.16s ease, box-shadow 0.16s ease;
}

.otp-cell:focus {
  outline: none;
  border-color: var(--color-beacon);
  box-shadow: 0 0 0 3px rgb(227 93 118 / 16%);
}

.otp-cell:disabled {
  cursor: not-allowed;
  opacity: 0.65;
}

.otp-input.is-disabled {
  opacity: 0.8;
}

@media (max-width: 420px) {
  .otp-input {
    gap: 6px;
  }

  .otp-cell {
    width: 40px;
    height: 44px;
    font-size: 18px;
  }
}
</style>
