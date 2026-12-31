# 데일리 뉴스

평일 아침·저녁 예약 작업이 뉴스 30선(주식·정치·세계)을 정리해 `editions/`에 JSON으로 올리고, 안드로이드 앱이 받아서 보여 준다.

- `index.html` 앱 화면. 고치면 `<meta name="build">` 숫자를 1 올린다. 앱이 새 화면을 받아 다음 실행부터 쓴다(재설치 불필요).
- `index.json` 회차 목록 / `editions/` 회차 본문(이틀 지나면 삭제) / `seen.json` 최근 7일 제목(중복 방지)
- `tools/publish.py 회차.json --push` 회차를 검사하고 올린다. 위 세 가지는 직접 고치지 않는다.
- 앱은 평일 08:30·23:10에 한 번씩, 그리고 열 때마다 새 회차를 확인한다(`android/.../Schedule.java`).
- `android/` 앱 소스와 `build.sh`. 알림·저장 같은 기기 기능을 고칠 때만 다시 빌드한다.
- `daily-news.apk` 설치 파일
- `calendar.json` 주요 일정 표(금리·지표·실적). `tools/publish.py --cal 조각.json --push`로 바뀐 것만 합친다. 형식은 `tools/calendar_store.py` 맨 위 설명을 본다. 지난 일정은 7일 뒤 지워진다. `--todo`는 결과를 채울 일정을 보여 준다.
