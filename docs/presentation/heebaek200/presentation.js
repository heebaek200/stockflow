/** StockFlow 발표의 화면 전환, 자료 확대와 시연 영상 재생을 관리한다. */
(() => {
  'use strict'

  const deck = document.querySelector('#deck')
  const slides = Array.from(deck.querySelectorAll('.slide'))
  const cookies = deck.querySelectorAll('#stock i')
  const toc = document.querySelector('#contents')
  const tocPosition = toc.querySelector('#toc-position')
  const pageLinks = slides.map(slide => toc.querySelector(`.chapters a[href="#${slide.id}"]`))
  const viewer = document.querySelector('#viewer')
  const canvas = viewer.querySelector('.canvas')
  const zoom = viewer.querySelector('#zoom')
  const prev = document.querySelector('#back')
  const next = document.querySelector('#next')
  const fullscreen = document.querySelector('#full')
  const number = document.querySelector('#position')
  const pad = n => String(n).padStart(2, '0')
  const decisionPage = deck.querySelector('#three-1')
  const decisions = Array.from(decisionPage.querySelectorAll('[data-decision]'))
  let decisionStep = 1
  let current = -1
  let swipe = null

  // 한 장에서 순차 공개하는 내용은 쪽수에 더하지 않고 실제 슬라이드 순서를 따른다.
  pageLinks.forEach((link, index) => {
    if (!link) return
    const page = document.createElement('span')
    page.textContent = pad(index + 1)
    link.prepend(page)
  })

  /** 자료의 출처에 맞춰 캡처 위에 표시할 도구 모음과 제목을 고른다. */
  function captureInfo(path) {
    if (!path.endsWith('.png') || path === 'captures/mail.png') return null
    const name = path.split('/').pop().slice(0, -4)
    if (name.startsWith('doc-wiki')) return ['github', 'Wiki']
    if (name.startsWith('doc-')) return ['github', 'README.md']
    if (name.startsWith('project-')) return ['github', 'Projects']
    if (name === 'daily-reports') return ['github', 'Discussions']
    if (name === 'actions') return ['github', 'Actions']
    if (name.startsWith('test-')) return ['github', 'docs']
    if (['cookie-receipt', 'cookie-sale', 'cookie-stocktake', 'stock-alerts', 'ui-sales'].includes(name)) return ['phone']
    if (name === 'ui-round1') return ['browser', 'StockFlow · 1차 시안']
    if (name === 'ui-round2') return ['browser', 'StockFlow · 2차 시안']
    if (name === 'ui-dashboard') return ['browser', 'StockFlow · 네이비 플로우']
    if (name === 'ui-compare') return ['browser', 'StockFlow · 판매 화면 비교']
    if (name === 'plan') return ['browser', 'StockFlow · 개발 일정표']
    if (name === 'sdd-masked') return ['browser', 'StockFlow · 재고 실사 명세']
    if (name === 'terminal') return ['browser', 'Terminal']
    if (name.startsWith('recommendation-')) return ['browser', 'StockFlow · 발주 추천 예시']
    if (path.startsWith('media/')) return ['browser', 'stockflow-demo.duckdns.org']
    if (name === 'mkdocs') return ['browser', 'MkDocs · StockFlow']
    if (name === 'design-log' || name.startsWith('three-')) return ['browser', 'MkDocs · 설계 결정 기록']
    if (['deploy-index', 'redis', 'requests', 'roll', 'timeout'].includes(name)) {
      return ['browser', 'MkDocs · 배포 기록']
    }
    return ['github', 'docs/contributions']
  }

  /** 캡처별로 독립된 장식을 만들고, 주소와 메뉴는 실제 링크와 구분한다. */
  function captureBar([type, label]) {
    const bar = document.querySelector('#' + type + '-chrome').content.firstElementChild.cloneNode(true)
    const title = bar.querySelector('.repo-tab, .address span')
    if (title) title.textContent = label
    if (label === 'Terminal') bar.classList.add('terminal-bar')
    return bar
  }

  /** 이미지의 원본 비율을 유지하면서 여백까지 테두리로 감싸지 않도록 한다. */
  function frameShot(img) {
    const info = captureInfo(img.getAttribute('src'))
    if (!info) return
    const button = img.parentElement
    const frame = document.createElement('span')
    frame.className = 'capture-frame'
    const fit = () => button.style.setProperty('--image-ratio', img.naturalWidth / img.naturalHeight)
    if (img.naturalHeight) fit()
    else img.addEventListener('load', fit, { once: true })
    button.classList.add('framed-shot', info[0] + '-shot')
    frame.append(captureBar(info), img)
    button.append(frame)
  }

  // 팀원 배너처럼 확대 자료와 미리보기가 다른 경우도 있어 실제로 보이는 이미지를 기준으로 한다.
  deck.querySelectorAll('.shot > img[src$=".png"]').forEach(frameShot)
  // 문서에서 일부를 발췌한 화면에도 원문과 같은 도구 모음을 붙인다.
  deck.querySelectorAll('.excerpt, .decision-extract').forEach(button => {
    button.prepend(captureBar(captureInfo(button.dataset.view)))
  })

  /** 외부 주소 대신 각 슬라이드의 고유 ID로 현재 위치를 복원한다. */
  function fromHash() {
    // 통합한 장의 기존 주소도 같은 내용을 담은 새 화면으로 연결한다.
    const aliases = {
      '#decisions': '#friday', '#service': '#demo', '#recommendation-policy': '#videos',
      '#outcomes': '#demo', '#butter-cookie': '#receipt', '#opening': '#receipt',
      '#alert': '#closing-count', '#handover': '#closing-count',
      '#compare': '#videos', '#zero': '#videos', '#draft': '#videos',
      '#staff': '#roles', '#permission': '#roles', '#boards-access': '#roles', '#access': '#roles',
      '#week': '#goal', '#plan': '#goal', '#trouble-goal': '#wiki',
      '#boards': '#projects', '#domains': '#projects', '#blocked': '#projects',
      '#fullstack': '#team', '#owners': '#team',
      '#spec': '#sdd', '#stocktake-spec': '#sdd', '#foundation': '#fourth-day',
      '#reports': '#collaboration', '#discussion': '#collaboration', '#report-log': '#collaboration',
      '#reviews-start': '#review', '#reviews': '#review', '#receipt-review': '#review',
      '#peer-tests': '#order-review',
      '#mail': '#qa', '#feedback': '#qa',
      '#stack': '#architecture', '#stack-server': '#architecture', '#stack-tests': '#ci',
      '#tree': '#sdd', '#tree-ops': '#deployment', '#erd': '#sdd', '#erd-stock': '#closing-count',
      '#api': '#demo', '#features': '#review', '#retry': '#review', '#stocktake': '#sdd',
      '#observation': '#demo', '#gemini': '#demo', '#billing': '#fourth-day', '#cases': '#closing',
      '#balance': '#architecture', '#revoke': '#session', '#identity': '#session',
      '#cd': '#ci', '#stores': '#three-3', '#recovery': '#rolling'
    }
    const hash = aliases[location.hash] ?? location.hash
    const step = decisions.findIndex(item => '#' + item.dataset.decision === hash) + 1
    if (step) go(slides.indexOf(decisionPage), false, step)
    else go(slides.findIndex(slide => '#' + slide.id === hash), false)
  }

  /** 긴 GIF는 보이는 장이나 펼친 항목에서만 불러와 재생한다. */
  function syncMovies(slide) {
    slide.querySelectorAll('img[data-src]').forEach(img => {
      const group = img.closest('details')
      const play = slide === slides[current] && (!group || group.open)
      if (play && !img.hasAttribute('src')) {
        img.loading = 'eager'
        img.src = img.dataset.src
      } else if (!play) {
        img.removeAttribute('src')
      }
    })
  }

  /** 장 번호에 맞춰 구석의 접시에서 위에 쌓인 쿠키부터 비운다. */
  function updateStock() {
    const progress = current / (slides.length - 1)
    const left = Math.max(0, Math.ceil((1 - current / (slides.length - 2)) * cookies.length))
    cookies.forEach((cookie, i) => cookie.classList.toggle('used', i >= left))
    deck.style.setProperty('--done', progress)
  }

  /** 앞선 결정은 남기고 현재 날짜의 기록과 구현 화면을 보여 준다. */
  function showDecision(step) {
    decisionStep = step
    decisions.forEach((item, index) => {
      item.hidden = index + 1 > step
      if (index + 1 === step) item.setAttribute('aria-current', 'step')
      else item.removeAttribute('aria-current')
    })
    decisionPage.querySelectorAll('[data-at]').forEach(figure => {
      figure.hidden = !figure.dataset.at.split(' ').includes(String(step))
    })
  }

  /** 같은 페이지에서 결정을 하나씩 펼치거나 되짚은 뒤 옆 페이지로 이동한다. */
  function move(direction) {
    const step = decisionStep + direction
    if (slides[current] === decisionPage && step >= 1 && step <= decisions.length) {
      go(current, true, step)
    } else {
      go(current + direction)
    }
  }

  /** 문단 안에서는 본문만 전환하고, 현재 페이지의 요소만 키보드 포커스를 받게 한다. */
  function go(index, save = true, step) {
    const target = Math.max(0, Math.min(slides.length - 1, index))
    const slide = slides[target]
    let anchor = slide.id
    if (slide === decisionPage) {
      showDecision(step ?? (target < current ? decisions.length : 1))
      anchor = decisions[decisionStep - 1].dataset.decision
    }
    if (save) history.replaceState(null, '', '#' + anchor)
    if (target === current) return
    const previous = slides[current] ?? slides[0]
    // 독립 장면을 오갈 때는 고정할 제목이 없으므로 화면 전체를 전환한다.
    const keepTitle = current >= 0 && previous.dataset.chapter === slide.dataset.chapter
      && !previous.matches('.scene') && !slide.matches('.scene')
    deck.classList.toggle('within-chapter', keepTitle)
    deck.style.setProperty('--direction', target > current ? 1 : -1)
    pageLinks[current]?.removeAttribute('aria-current')
    current = target
    if (previous !== slides[current]) {
      previous.inert = true
      previous.classList.remove('active')
      syncMovies(previous)
    }
    slide.inert = false
    slide.scrollTop = 0
    slide.querySelector('.body').scrollTop = 0
    slide.classList.add('active')
    deck.classList.toggle('ink', slide.matches('.forest, .film, .roast'))
    number.textContent = pad(current + 1) + ' / ' + slides.length
    tocPosition.textContent = number.textContent
    pageLinks[current]?.setAttribute('aria-current', 'page')
    prev.disabled = current === 0
    next.disabled = current === slides.length - 1
    updateStock()
    syncMovies(slide)
    slide.querySelectorAll('img[src]').forEach(img => { img.loading = 'eager' })
  }

  /** 긴 캡처는 열자마자 너비에 맞춰 세로로 읽고, 확대하면 원본까지 살펴볼 수 있다. */
  function setZoom(enlarge) {
    canvas.classList.toggle('magnified', enlarge)
    canvas.classList.toggle('tall', !enlarge && canvas.dataset.tall === 'true')
    zoom.textContent = enlarge ? '화면 맞춤' : '확대'
    zoom.setAttribute('aria-pressed', String(enlarge))
    canvas.scrollTo(0, 0)
  }

  /** 현재 장을 그대로 두고 같은 자료의 고해상도 캡처 또는 반복 영상을 연다. */
  function openMedia(button) {
    const img = new Image()
    const info = captureInfo(button.dataset.view)
    if (info) viewer.querySelector('.dialog-bar').prepend(captureBar(info))
    img.alt = button.title
    viewer.querySelector('h2').textContent = img.alt
    canvas.dataset.tall = 'false'
    canvas.replaceChildren(img)
    setZoom(false)
    viewer.showModal()
    img.onload = () => {
      if (canvas.firstChild !== img) return
      canvas.style.setProperty('--natural', img.naturalWidth + 'px')
      canvas.dataset.tall = String(img.naturalHeight > img.naturalWidth * 1.45)
      setZoom(false)
    }
    img.src = button.dataset.view
  }

  /** 모바일에서도 관계선을 따라갈 수 있도록 같은 SVG를 확대 창에 표시한다. */
  function openMap(button) {
    const diagram = button.querySelector('svg').cloneNode(true)
    const arrow = diagram.querySelector('marker')
    if (arrow) {
      arrow.id = 'magnified-arrow'
      diagram.querySelectorAll('[marker-end]').forEach(line => {
        line.setAttribute('marker-end', 'url(#magnified-arrow)')
      })
    }
    viewer.querySelector('h2').textContent = button.title
    canvas.dataset.tall = 'false'
    canvas.replaceChildren(diagram)
    viewer.showModal()
    setZoom(window.innerWidth < 980)
  }

  /** 브라우저가 제공하는 전체 화면 전환을 사용한다. */
  async function toggleFull() {
    if (!document.fullscreenEnabled) return
    try {
      if (document.fullscreenElement) await document.exitFullscreen()
      else await document.documentElement.requestFullscreen()
    } catch {
      fullscreen.title = '브라우저의 전체 화면 기능을 사용하십시오.'
    }
  }

  /** 목차가 길어도 발표 중인 쪽을 바로 볼 수 있게 한다. */
  function openIndex() {
    toc.showModal()
    const link = pageLinks[current]
    link?.focus({ preventScroll: true })
    link?.scrollIntoView({ block: 'center' })
  }

  prev.addEventListener('click', () => move(-1))
  next.addEventListener('click', () => move(1))
  document.querySelector('#index').addEventListener('click', openIndex)
  fullscreen.hidden = !document.fullscreenEnabled
  fullscreen.addEventListener('click', toggleFull)
  document.addEventListener('fullscreenchange', () => {
    fullscreen.setAttribute('aria-pressed', String(Boolean(document.fullscreenElement)))
  })
  toc.addEventListener('click', event => {
    const extra = event.target.closest('[data-view]')
    if (extra) { openMedia(extra); return }
    const anchor = event.target.closest('a')
    if (!anchor) return
    event.preventDefault()
    toc.close()
    go(pageLinks.indexOf(anchor), true, 1)
  })
  deck.addEventListener('click', event => {
    const button = event.target.closest('[data-view]')
    if (button) openMedia(button)
    const map = event.target.closest('.map-open')
    if (map) openMap(map)
  })
  viewer.addEventListener('close', () => {
    viewer.querySelector('.capture-bar')?.remove()
    canvas.replaceChildren()
  })
  zoom.addEventListener('click', () => setZoom(!canvas.classList.contains('magnified')))
  canvas.addEventListener('click', () => zoom.click())
  for (const modal of [toc, viewer]) {
    modal.querySelector('.close').addEventListener('click', () => modal.close())
    modal.addEventListener('click', event => {
      if (event.target === modal) modal.close()
    })
  }
  const groups = deck.querySelectorAll('details')
  groups.forEach(group => group.addEventListener('toggle', () => {
    if (group.open) {
      groups.forEach(other => {
        if (other !== group && other.open) other.open = false
      })
    }
    syncMovies(group.closest('.slide'))
  }))

  window.addEventListener('hashchange', fromHash)
  window.addEventListener('keydown', event => {
    if (event.altKey || event.ctrlKey || event.metaKey) return
    if (event.key.toLowerCase() === 'm' && toc.open && !viewer.open) { toc.close(); return }
    if (viewer.open || toc.open) return
    if (event.key === ' ' && event.target.closest('button:focus-visible, a, summary')) return
    switch (event.key.toLowerCase()) {
      case 'arrowright': case 'pagedown': case ' ':
        move(event.shiftKey ? -1 : 1)
        break
      case 'arrowleft': case 'pageup': move(-1); break
      case 'home': go(0); break
      case 'end': go(slides.length - 1); break
      case 'm': openIndex(); break
      case 'f': toggleFull(); break
      default: return
    }
    event.preventDefault()
  })
  deck.addEventListener('touchstart', event => {
    swipe = event.touches.length === 1 ? event.touches[0] : null
  }, { passive: true })
  deck.addEventListener('touchend', event => {
    if (!swipe || window.visualViewport?.scale > 1) return
    const dx = event.changedTouches[0].clientX - swipe.clientX
    const dy = event.changedTouches[0].clientY - swipe.clientY
    if (Math.abs(dx) > 52 && Math.abs(dx) > Math.abs(dy) * 1.6) move(dx < 0 ? 1 : -1)
    swipe = null
  }, { passive: true })
  deck.addEventListener('touchcancel', () => { swipe = null })
  fromHash()
})()
