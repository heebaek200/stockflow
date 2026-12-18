/** 메뉴와 안내 화면에서 공통으로 쓰는 선 아이콘 경로다. */
const paths = {
  bread: 'M5 20V11a4 4 0 0 1 0-8h14a4 4 0 1 1 0 8v9zM9 8h.01M14 11h.01M10 15h.01',
  coffee: 'M3 9h14v5a7 7 0 0 1-14 0ZM17 10h2a3 3 0 0 1 0 6h-2M7 6V3M12 6V3',
  cake: 'M3 11l15-7 3 7v9H3zM3 11h18M3 16h18M14 6q-4-4 2-4',
  drink: 'M5 8h14l-2 13H7zM4 5h16M12 8l2-6h4',
  milk: 'M8 3h8v4l3 4v10H5V11l3-4V3Zm0 4h8M5 11h14m-5 0v10',
  grain: 'M3 21 17 7M8 16Q1 14 4 8q5 3 4 8Zm4-4Q5 10 8 4q5 3 4 8Zm-4 4q6-2 8 3-7 3-8-3Zm4-4q6-2 8 3-7 3-8-3Zm4-4q-1-6 5-6 0 6-5 6Z',
  leaf: 'M4 16C0 4 14 6 20 2c1 8-1 22-14 17M2 22l12-12',
  salt: 'm8 7-3 13h14L16 7ZM7 7q0-5 5-5t5 5M8 15h8M11 4h.1m2 0h.1',
  calendar: 'M5 5h14a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2ZM3 10h18M8 3v4M16 3v4',
  table: 'M3 4h18v16H3zM3 10h18M3 15h18M10 10v10',
  plus: 'M12 4v16M4 12h16',
  check: 'm4 12 5 5 11-11',
  trend: 'm2 17 7-7 4 4 8-9M14 5h7v7',
  edit: 'M4 16 16 4l4 4L8 20H4v-4ZM13 7l4 4M13 20h7',
  refresh: 'M20 9a8 8 0 1 0-1 8M20 3v6h-6',
  trash: 'M4 6h16M9 6V3h6v3M6 6l1 15h10l1-15M10 10v7M14 10v7',
  cycle: 'M20 10a8 8 0 0 0-15-2L3 11m0-6v6h6m-5 3a8 8 0 0 0 15 2l2-3m0 6v-6h-6',
  grid: 'M3 3h7v7H3zM14 3h7v7h-7zM3 14h7v7H3zM14 14h7v7h-7z',
  box: 'M3 7l9-5 9 5v10l-9 5-9-5zM3 7l9 5 9-5M12 12v10M7.5 4.5l9 5v3',
  message: 'M6 18H5a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2h-8l-5 4ZM7 9h10M7 13h6',
  menu: 'M3 6h18M3 12h18M3 18h18',
  close: 'm6 6 12 12M18 6 6 18',
  down: 'm6 9 6 6 6-6',
  bell: 'M18 8a6 6 0 0 0-12 0c0 7-3 7-3 9h18c0-2-3-2-3-9M10 21h4',
  left: 'm15 5-7 7 7 7',
  right: 'm9 5 7 7-7 7',
  arrow: 'M4 12h16M13 5l7 7-7 7',
  incoming: 'M12 2v13M7 10l5 5 5-5M4 14v6h16v-6',
  outgoing: 'M12 15V2M7 7l5-5 5 5M4 14v6h16v-6',
  receipt: 'M5 3h14v19l-3.5-2.5L12 22l-3.5-2.5L5 22zM9 8h6M9 12h6M9 16h3',
  list: 'M9 5H5v16h14V5h-4M9 3h6v4H9zM9 14l2 2 4-5',
  cart: 'M2 4h3l3 12h11l3-9H6M10 20a1 1 0 1 1-2 0 1 1 0 1 1 2 0M19 20a1 1 0 1 1-2 0 1 1 0 1 1 2 0',
  spark: 'M10 4c1 7 2 8 8 9-6 1-7 2-8 9-1-7-2-8-8-9 6-1 7-2 8-9ZM19 2v6M16 5h6',
  settings: 'M3 7h4M11 7h10M3 17h10M17 17h4M11 7a2 2 0 1 1-4 0 2 2 0 1 1 4 0M17 17a2 2 0 1 1-4 0 2 2 0 1 1 4 0',
  store: 'M4 11v10h16V11M3 8l2-5h14l2 5a3 3 0 0 1-6 0 3 3 0 0 1-6 0 3 3 0 0 1-6 0M9 21v-6h6v6',
  wallet: 'M20 8V6H5a2 2 0 0 1 0-4h12v4M3 4v14q0 2 2 2h15v-4M21 10h-5a3 3 0 0 0 0 6h5zM16 13h.1',
  truck: 'M2 5h12v12H7M3 17H2V5m12 4h4l4 5v3h-2m-4 0h-2M7 18a2 2 0 1 1-4 0 2 2 0 1 1 4 0Zm13 0a2 2 0 1 1-4 0 2 2 0 1 1 4 0Z',
  people: 'M14 8a4 4 0 1 1-8 0 4 4 0 1 1 8 0ZM3 20v-1a7 5 0 0 1 14 0v1M18 5q5 3 0 6M19 15q4 1 3 5',
  board: 'M4 4h16v16H4zM8 8h8M8 12h8M8 16h5',
  checklist: 'M4 5l2 2 3-4M12 6h9M4 12l2 2 3-4M12 13h9M4 19l2 2 3-4M12 20h9',
  user: 'M16 8a4 4 0 1 1-8 0 4 4 0 1 1 8 0M4 21v-1a8 6 0 0 1 16 0v1',
  lock: 'M5 10h14v11H5zM8 10V7a4 4 0 1 1 8 0v3M12 14v3',
  search: 'M18 10.5a7.5 7.5 0 1 1-15 0 7.5 7.5 0 1 1 15 0ZM16 16l5 5',
  alert: 'm10.2 4.4-8 14A1.8 1.8 0 0 0 4 21h16a1.8 1.8 0 0 0 1.8-2.6l-8-14a2 2 0 0 0-3.6 0ZM12 10v4M12 17h.01',
}

/** 의미는 인접 텍스트 또는 버튼의 접근 가능한 이름으로 전달한다. */
export function Icon({ name, size = 18 }) {
  return <svg width={size} height={size} viewBox="0 0 24 24" aria-hidden="true" className="shrink-0"
    fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round">
    <path d={paths[name]} />
  </svg>
}
