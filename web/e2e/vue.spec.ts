import { test, expect } from '@playwright/test'

/**
 * 冒烟测试：只验证前端路由守卫与表单交互，不依赖后端。
 * 运行前需启动 dev server（Playwright 配置里会自动拉起 pnpm dev）。
 */
test('未登录访问根路径会跳转到登录页', async ({ page }) => {
  await page.goto('/')

  await expect(page).toHaveURL(/\/login$/)
  await expect(page.getByRole('heading', { name: '企业智能知识库' })).toBeVisible()
  await expect(page.getByPlaceholder('3~64 个字符')).toBeVisible()
})

test('登录/注册切换会显示昵称输入框', async ({ page }) => {
  await page.goto('/login')

  await page.getByRole('button', { name: '注册' }).click()

  await expect(page.getByPlaceholder('不填则使用用户名')).toBeVisible()
  await expect(page.locator('button[type="submit"]')).toHaveText('注册并登录')
})

test('空表单提交给出前端校验提示', async ({ page }) => {
  await page.goto('/login')

  await page.locator('button[type="submit"]').click()

  await expect(page.getByText('请输入用户名和密码')).toBeVisible()
})
