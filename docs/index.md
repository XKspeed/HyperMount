---
layout: home

hero:
  name: HyperMount
  # 待补充：一句话说清「这是什么 / 解决什么问题」
  text: 待补充
  image:
    src: /app-icon.svg
    alt: HyperMount
  actions:
    # 下载不直接给 GitHub：滚到页面底部的两张卡 那里才有镜像入口
    - theme: brand
      text: 下载
      link: "#download"
    - theme: alt
      text: 快速开始
      link: /quickstart
    - theme: alt
      text: GitHub
      link: https://github.com/XKspeed/HyperMount
    - theme: alt
      text: Gitee
      link: https://gitee.com/xzj3212/HyperMount

# 待补充：三张卡片各写一项核心能力（标题 + 一句话），图标按需要替换
features:
  - icon: |-
      <svg xmlns="http://www.w3.org/2000/svg" width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round">
        <path d="M20.5 12a8.5 8.5 0 1 1-2.49-6.01"/>
        <path d="M20.5 3.8v4.3h-4.3"/>
      </svg>
    title: 待补充
    details: 待补充
  - icon: |-
      <svg xmlns="http://www.w3.org/2000/svg" width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round">
        <path d="M4 9.5h2.6L11 5.6v12.8L6.6 14.5H4z"/>
        <path d="M15.4 9a4.2 4.2 0 0 1 0 6"/>
        <path d="M18.2 6.4a8 8 0 0 1 0 11.2"/>
      </svg>
    title: 待补充
    details: 待补充
  - icon: |-
      <svg xmlns="http://www.w3.org/2000/svg" width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round">
        <path d="M12 3.2 3.4 7.6 12 12l8.6-4.4z"/>
        <path d="M3.4 12 12 16.4 20.6 12"/>
        <path d="M3.4 16.4 12 20.8l8.6-4.4"/>
      </svg>
    title: 待补充
    details: 待补充
---


<section class="home-section" id="download">
  <div class="dl-card">
    <div>
      <h2>模块 <span data-module-version>最新版</span></h2>
      <div class="dl-meta">
        <span>systemui_mount</span>
        <span>Magisk / KernelSU / APatch</span>
        <span>核心模块</span>
      </div>
    </div>
    <div class="dl-actions">
      <a class="VPButton medium brand" data-module-download href="https://github.com/XKspeed/HyperMount/releases/latest">下载模块 zip</a>
      <a class="VPButton medium alt" data-module-mirror href="https://gitee.com/xzj3212/HyperMount/releases">走镜像下载</a>
    </div>
  </div>

  <div class="dl-card">
    <div>
      <h2>应用 <span data-version>最新版</span></h2>
      <div class="dl-meta">
        <span>Android 15+</span>
        <span>需 Root</span>
        <span>AGPL-3.0</span>
      </div>
    </div>
    <div class="dl-actions">
      <a class="VPButton medium brand" data-download href="https://github.com/XKspeed/HyperMount/releases/latest">下载 APK</a>
      <a class="VPButton medium alt" data-mirror href="https://gitee.com/xzj3212/HyperMount/releases">走镜像下载</a>
    </div>
  </div>
</section>
