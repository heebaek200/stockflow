/** 해운대점 와이어프레임에서만 사용하는 글과 댓글 예시다. */
const people = {
  owner: { role: '점주', name: '김하늘' },
  staff: { role: '점원', name: '김하늘' },
  coworker: { role: '점원', name: '이서준' },
  former: { role: '점원', name: '삭제된 점원' }
}
const posts = [
  { id: '4', category: '재고', title: '오후 교대 시 우유 입고 확인 부탁드립니다', author: 'staff', date: '12.14 09:10',
    content: '우유 12팩이 오후 2시에 도착합니다. 수량 확인 후 냉장고 안쪽에 넣어 주세요.',
    comments: [
      { author: 'owner', date: '12.14 09:20', content: '입고 수량이 다르면 알려 주세요.' },
      { author: 'staff', date: '12.14 09:25', content: '거래명세서는 계산대 아래에 두었습니다.' }
    ] },
  { id: '3', category: '시설', title: '제빙기 점검 시간 안내', author: 'owner', date: '12.13 15:20',
    content: '내일 오전 10시부터 30분간 제빙기를 점검합니다. 미리 얼음을 준비해 주세요.',
    comments: [{ author: 'staff', date: '12.13 15:30', content: '오픈할 때 준비해 두겠습니다.' }] },
  { id: '2', category: '고객 응대', title: '분실물은 계산대 아래에 보관 중입니다', author: 'former', date: '12.13 11:30',
    content: '창가 자리에 두고 가신 우산을 보관 중입니다. 색상과 특징을 확인한 후 전달해 주세요.', comments: [] },
  { id: '1', category: '일반', title: '마감 체크리스트 위치 변경', author: 'coworker', date: '12.12 18:00',
    content: '새 체크리스트는 출입문 옆에 있습니다.',
    comments: [{ author: 'former', date: '12.12 18:10', content: '기존 양식은 정리했습니다.' }] }
]

const query = new URLSearchParams(location.search)
const from = ['owner', 'onboarding', 'dashboard'].includes(query.get('from')) ? query.get('from') : 'work'
const viewer = from === 'owner' || from === 'onboarding' ? 'owner' : 'staff'
const home = from === 'owner' ? 'dashboard' : from
const page = document.querySelector('main').dataset.page
const post = posts.find(item => item.id === (query.get('post') ?? posts[0].id))

/** 예시 이름이 같아도 역할과 작성 계정을 구분해 표시한다. */
function byline(author) {
  const person = people[author]
  return person.role + ' · ' + person.name
}

/** 목록으로 돌아와도 같은 계정 예시와 검색 조건을 유지한다. */
function boardLink(file, id) {
  const params = new URLSearchParams(query)
  if (id) params.set('post', id)
  else params.delete('post')
  return file + (params.size ? '?' + params : '')
}

document.querySelector('#home').href = from === 'owner' ? 'dashboard.html?from=owner' : home + '.html'
document.querySelector('#home').textContent = { work: '점원 업무', onboarding: '첫 설정', dashboard: '대시보드' }[home]
document.querySelector('#account').textContent = '해운대점 · ' + byline(viewer)
document.querySelectorAll('[data-list]').forEach(link => { link.href = boardLink('handover-board.html') })

/** 목록은 공개된 이름으로만 검색하며, 제목은 검색어를 그대로 포함하는지 확인한다. */
function showList() {
  const form = document.querySelector('form')
  const select = form.querySelector('select')
  const search = form.querySelector('input[type=search]')
  form.elements.from.value = from
  select.value = query.has('authorName') ? 'authorName' : 'title'
  search.name = select.value
  search.value = query.get(search.name) ?? ''
  select.onchange = () => { search.name = select.value }
  const keyword = search.value.trim()
  const tbody = document.querySelector('tbody')
  for (const item of posts) {
    const match = select.value === 'title' ? item.title.includes(keyword) : people[item.author].name === keyword
    if (keyword && !match) continue
    const row = tbody.insertRow()
    row.insertCell().textContent = item.category
    const link = document.createElement('a')
    link.href = boardLink('handover-board-detail.html', item.id)
    link.textContent = item.title
    row.insertCell().append(link)
    row.insertCell().textContent = byline(item.author) + (item.author === viewer ? ' · 내 글' : '')
    row.insertCell().textContent = item.date
  }
  document.querySelector('#write').href = boardLink('handover-board-form.html')
  document.querySelector('#reset').href = 'handover-board.html?from=' + from
  document.querySelector('#empty').hidden = tbody.rows.length > 0
  if (!tbody.rows.length) document.querySelector('nav').remove()
}

/** 글과 각 댓글의 작성자를 독립적으로 비교한다. */
function showDetail() {
  document.querySelector('h1').textContent = post.title
  document.querySelector('main > article strong').textContent = post.category + ' · ' + byline(post.author) + ' · ' + post.date
  document.querySelector('main > article p').textContent = post.content
  document.querySelector('#edit').href = boardLink('handover-board-form.html', post.id)
  if (post.author !== viewer) document.querySelectorAll('[data-mine]').forEach(item => item.remove())
  const comments = document.querySelector('#comments')
  comments.querySelector('h2').textContent = '댓글 ' + post.comments.length + '개'
  const template = comments.querySelector('template')
  for (const reply of post.comments) {
    const article = template.content.firstElementChild.cloneNode(true)
    article.querySelector('strong').textContent = byline(reply.author) + ' · ' + reply.date
    article.querySelector('p').textContent = reply.content
    if (reply.author === viewer) article.querySelector('textarea').value = reply.content
    else article.querySelector('details').remove()
    template.before(article)
  }
}

/** 작성과 수정에 같은 입력란을 사용한다. */
function showEdit() {
  document.querySelector('h1').textContent = '인수인계 수정'
  const select = document.querySelector('select')
  select.value = [...select.options].find(option => option.textContent === post.category).value
  document.querySelector('input').value = post.title
  document.querySelector('textarea').value = post.content
  document.querySelector('.actions a').href = boardLink('handover-board-detail.html', post.id)
}

if (page === 'list') showList()
else if (!post || (page === 'form' && query.has('post') && post.author !== viewer)) {
  document.querySelector('h1').textContent = post ? '작성자만 수정할 수 있습니다.' : '글을 찾을 수 없습니다.'
  document.querySelectorAll('main > article, main > section, main > details').forEach(item => item.remove())
} else if (page === 'detail') showDetail()
else if (query.has('post')) showEdit()

document.querySelectorAll('.notice').forEach(notice => {
  notice.textContent = '해운대점 점주와 점원에게 작성자 ‘' + byline(viewer) + '’이 공개됩니다.'
})
