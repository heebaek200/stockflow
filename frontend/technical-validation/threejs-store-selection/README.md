# Three.js 점포 선택 기술검증

Issue #11용 독립 실행 샘플입니다. React/Vite 화면에서 가상 점포 7곳을 3D 모델 또는 접근 가능한 일반 버튼으로 고르고, 선택된 점포 ID를 샘플 호출 화면에 전달합니다.

## 실행

저장소 루트 `C:\cbk\stockflow`에서 실행합니다.

```powershell
cd frontend/technical-validation/threejs-store-selection
node ../../node_modules/vite/bin/vite.js --host 0.0.0.0 --port 4174 --strictPort
```

브라우저에서 `http://localhost:4174/`를 엽니다. 이 샘플은 기존 `frontend/node_modules`의 Vite와 React를 사용하므로 프런트엔드 의존성을 먼저 설치해야 합니다. Three.js 모듈은 고정 버전 `0.187.0`을 jsDelivr에서 불러옵니다. 외부 CDN에 연결할 수 없거나 WebGL 초기화에 실패하면 점포 버튼은 계속 사용할 수 있습니다.

Vite가 포트 4174에서 이미 실행 중이면 기존 서버를 재사용하세요. 다른 포트가 필요하면 `--port` 값을 바꾸고 아래 검증 URL도 해당 포트로 바꿉니다. `--bypass-lock`으로 두 번째 개발 서버를 강제로 띄우면 어떤 서버에 접속 중인지 혼동될 수 있습니다.

## 검증 경로

- 3D 선택: 건물 클릭 또는 터치 → 선택된 점포 이름과 ID가 표시된 도착 화면 → `점포 선택으로 돌아가기`
- 대체 UI: `http://localhost:4174/?webgl=off` → 점포 버튼 선택 → 같은 도착 화면
- 다점포 검색: `http://localhost:4174/?storeCount=40&diagnostics=1`에서 40개 중 이름·지역·ID로 검색합니다. 3D에는 첫 7개 모델을 표시하고 전체 목록에서 선택합니다.
- 3D 키보드 이동: Tab으로 3D 캔버스에 초점을 둔 뒤 방향키로 모델 링을 이동하고 Home/End로 첫째·마지막 모델에 초점을 둡니다. 초점된 모델 위에 점포명이 표시되고 카메라가 확대해 따라가며, Tab으로 장면을 나가면 전체 보기로 돌아옵니다. Enter/Space로 초점된 모델을 선택합니다. 이후 Tab은 검색창, 점포 버튼 7개, 장면 버튼 순서로 화면 전체를 이동합니다.
- 반복 마운트와 성능 계측: URL에 `&diagnostics=1`을 붙이면 첫 목록 선택 시각, 첫 3D 프레임, FPS 표본, 장면 생성·정리 횟수, 정리 리소스 수를 화면에서 확인합니다.
- 단위 테스트: 샘플 디렉터리에서 `node --test tests/storeNavigation.test.js`를 실행합니다.

기본 실행은 가상 점포 7곳을 사용합니다. `storeCount`는 2~200 범위에서 검색과 키보드 조작의 목록 크기를 확인하는 선택형 테스트 매개변수이며, 3D 장면은 최대 7개 모델만 표시합니다. 실제 API, 인증, 권한 확인, 서비스 라우팅, 최종 그래픽은 포함하지 않습니다. 상세 시나리오와 실행 결과는 저장소의 `docs/technical-validation/threejs-store-selection.md`를 참고하세요.

## 적용 범위

가상 데이터만 사용하는 검증 화면이며 실제 API, 인증, 권한 확인, 서비스 라우팅, 최종 그래픽은 포함하지 않습니다. 상세 시나리오와 실행 결과는 저장소의 `docs/technical-validation/threejs-store-selection.md`를 참고하세요.
