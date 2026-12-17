<script setup lang="ts">
import { onBeforeUnmount, ref } from 'vue'
import MarkdownIt, { type Token } from 'markdown-it'
import PageHeader from '@/components/PageHeader.vue'
import guideSource from '@/content/shyid-developer-guide.md?raw'

interface GuideHeading {
  id: string
  level: number
  text: string
}

const markdown = new MarkdownIt({
  html: false,
  linkify: true,
  breaks: false,
})

const guideContent = ref<HTMLElement | null>(null)
const copyTimers = new WeakMap<HTMLButtonElement, number>()

function inlineText(token: Token | undefined): string {
  if (!token || token.type !== 'inline' || !token.children) {
    return token?.content ?? ''
  }
  return token.children
    .filter((child) => child.type === 'text' || child.type === 'code_inline')
    .map((child) => child.content)
    .join('')
}

function renderGuide(source: string): { html: string; headings: GuideHeading[] } {
  const tokens = markdown.parse(source, {})
  const headings: GuideHeading[] = []
  let headingIndex = 0

  for (let index = 0; index < tokens.length; index += 1) {
    const token = tokens[index]
    if (token.type !== 'heading_open') {
      continue
    }
    const level = Number(token.tag.slice(1))
    const text = inlineText(tokens[index + 1])
    if (level === 2 || level === 3) {
      const id = `guide-heading-${headingIndex}`
      headingIndex += 1
      token.attrSet('id', id)
      headings.push({ id, level, text })
    }
  }

  for (const token of tokens) {
    if (token.type !== 'link_open') {
      continue
    }
    const rawHref = token.attrGet('href')
    const href = typeof rawHref === 'string' ? rawHref : ''
    if (/^https?:\/\//.test(href)) {
      token.attrSet('target', '_blank')
      token.attrSet('rel', 'noopener noreferrer')
    }
  }

  const defaultFence = markdown.renderer.rules.fence
  markdown.renderer.rules.fence = (tokens, index, options, env, self) => {
    const rendered = defaultFence
      ? defaultFence(tokens, index, options, env, self)
      : self.renderToken(tokens, index, options)
    return `<div class="code-block"><button type="button" class="copy-code" data-copy-code>复制</button>${rendered}</div>`
  }

  try {
    return {
      html: markdown.renderer.render(tokens, markdown.options, {}),
      headings,
    }
  } finally {
    delete markdown.renderer.rules.fence
  }
}

const contentWithoutTitle = guideSource.replace(/^# .*(?:\r?\n)+/, '')
const rendered = renderGuide(contentWithoutTitle)
const guideHtml = rendered.html
const headings = rendered.headings

async function copyCode(event: MouseEvent) {
  const target = event.target instanceof Element
    ? event.target.closest<HTMLButtonElement>('[data-copy-code]')
    : null
  if (!target) {
    return
  }
  const code = target.parentElement?.querySelector('code')?.textContent ?? ''
  try {
    await navigator.clipboard.writeText(code)
    target.textContent = '已复制'
    const previousTimer = copyTimers.get(target)
    if (previousTimer) {
      window.clearTimeout(previousTimer)
    }
    copyTimers.set(target, window.setTimeout(() => {
      target.textContent = '复制'
    }, 1600))
  } catch {
    target.textContent = '复制失败'
  }
}

onBeforeUnmount(() => {
  for (const button of guideContent.value?.querySelectorAll<HTMLButtonElement>('[data-copy-code]') ?? []) {
    const timer = copyTimers.get(button)
    if (timer) {
      window.clearTimeout(timer)
    }
  }
})
</script>

<template>
  <section class="guide-page">
    <PageHeader
      title="接入指南"
      description="从创建应用到完成 OIDC 登录、刷新令牌和上线检查。"
    />

    <details class="page-card guide-toc-mobile">
      <summary>本页目录</summary>
      <nav aria-label="接入指南目录">
        <a
          v-for="heading in headings"
          :key="heading.id"
          :href="`#${heading.id}`"
          :class="{ nested: heading.level === 3 }"
        >
          {{ heading.text }}
        </a>
      </nav>
    </details>

    <div class="guide-layout">
      <aside class="page-card guide-toc">
        <strong>本页目录</strong>
        <nav aria-label="接入指南桌面目录">
          <a
            v-for="heading in headings"
            :key="heading.id"
            :href="`#${heading.id}`"
            :class="{ nested: heading.level === 3 }"
          >
            {{ heading.text }}
          </a>
        </nav>
      </aside>

      <article
        ref="guideContent"
        class="page-card guide-content"
        @click="copyCode"
        v-html="guideHtml"
      />
    </div>
  </section>
</template>

<style scoped>
.guide-layout {
  display: grid;
  grid-template-columns: 250px minmax(0, 1fr);
  gap: var(--space-4);
  align-items: start;
}

.guide-toc,
.guide-toc-mobile {
  padding: 16px;
}

.guide-toc {
  position: sticky;
  top: 20px;
  max-height: calc(100vh - 40px);
  overflow: auto;
}

.guide-toc strong,
.guide-toc-mobile summary {
  display: block;
  margin-bottom: 10px;
  color: var(--color-ink);
  font-size: 13px;
}

.guide-toc nav,
.guide-toc-mobile nav {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.guide-toc a,
.guide-toc-mobile a {
  padding: 5px 7px;
  border-radius: 7px;
  color: var(--color-silt);
  font-size: 12px;
  line-height: 1.45;
  text-decoration: none;
}

.guide-toc a:hover,
.guide-toc-mobile a:hover {
  color: var(--color-beacon);
  background: rgba(227, 93, 118, 0.08);
}

.guide-toc a.nested,
.guide-toc-mobile a.nested {
  padding-left: 18px;
}

.guide-content {
  min-width: 0;
  padding: clamp(20px, 4vw, 42px);
  font-size: 15px;
  line-height: 1.8;
  overflow-wrap: anywhere;
}

.guide-content :deep(h2),
.guide-content :deep(h3) {
  scroll-margin-top: 20px;
  color: var(--color-ink);
  line-height: 1.35;
}

.guide-content :deep(h2) {
  margin: 36px 0 14px;
  padding-top: 22px;
  border-top: 1px solid var(--color-line);
  font-size: 24px;
}

.guide-content :deep(h3) {
  margin: 26px 0 10px;
  font-size: 18px;
}

.guide-content :deep(h2:first-child) {
  margin-top: 0;
  padding-top: 0;
  border-top: 0;
}

.guide-content :deep(p),
.guide-content :deep(ul),
.guide-content :deep(ol) {
  margin: 10px 0;
}

.guide-content :deep(a) {
  color: var(--color-beacon);
  text-decoration-thickness: 1px;
  text-underline-offset: 3px;
}

.guide-content :deep(blockquote) {
  margin: 16px 0;
  padding: 12px 16px;
  border-left: 3px solid var(--color-beacon);
  border-radius: 0 10px 10px 0;
  background: rgba(227, 93, 118, 0.06);
  color: var(--color-silt);
}

.guide-content :deep(code) {
  padding: 2px 5px;
  border-radius: 5px;
  background: rgba(39, 35, 45, 0.07);
  font-size: 0.9em;
}

.guide-content :deep(table) {
  display: block;
  width: 100%;
  margin: 16px 0;
  overflow-x: auto;
  border-collapse: collapse;
}

.guide-content :deep(th),
.guide-content :deep(td) {
  padding: 9px 12px;
  border: 1px solid var(--color-line);
  text-align: left;
  vertical-align: top;
}

.guide-content :deep(th) {
  background: rgba(39, 35, 45, 0.035);
  white-space: nowrap;
}

.guide-content :deep(.code-block) {
  position: relative;
  margin: 16px 0;
}

.guide-content :deep(pre) {
  margin: 0;
  padding: 18px;
  border-radius: 12px;
  background: #211d26;
  color: #f5efe9;
  overflow-x: auto;
  line-height: 1.6;
}

.guide-content :deep(pre code) {
  padding: 0;
  background: transparent;
  color: inherit;
  font-size: 13px;
  white-space: pre;
}

.guide-content :deep(.copy-code) {
  position: absolute;
  z-index: 1;
  top: 9px;
  right: 9px;
  padding: 4px 9px;
  border: 1px solid rgba(255, 255, 255, 0.22);
  border-radius: 7px;
  background: rgba(255, 255, 255, 0.09);
  color: #f5efe9;
  font-size: 12px;
  cursor: pointer;
}

.guide-content :deep(hr) {
  margin: 28px 0;
  border: 0;
  border-top: 1px solid var(--color-line);
}

.guide-toc-mobile {
  display: none;
  margin-bottom: var(--space-4);
}

@media (max-width: 900px) {
  .guide-layout {
    grid-template-columns: minmax(0, 1fr);
  }

  .guide-toc {
    display: none;
  }

  .guide-toc-mobile {
    display: block;
  }

  .guide-content {
    padding: 20px;
  }
}
</style>
