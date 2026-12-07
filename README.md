# MovieDiary

Семестровый Android-проект в виде дневника фильмов и сериалов. Интерфейс, навигация и исходные ViewModel разработаны Михаилом Трофимовым. Слой данных, интеграцию TMDB и локальное хранение реализовал Влад Базяк.

## Запуск

1. Откройте корень проекта в Android Studio. Выберите JDK 17 для Gradle и установите Android SDK Platform 35. Минимальная версия устройства — Android 6.0 (API 23).
2. В настройках аккаунта TMDB получите **API Read Access Token**. Добавьте строку ниже в локальный `local.properties`, сохранив существующую строку `sdk.dir`. Укажите токен без кавычек. Переменная окружения с тем же именем подходит для командной строки и имеет приоритет. [Инструкция TMDB](https://developer.themoviedb.org/docs/getting-started)

   ```properties
   TMDB_READ_ACCESS_TOKEN=ваш_токен
   ```

   `local.properties` исключён из Git. Без токена приложение собирается, а каталог показывает сообщение о конфигурации. Значение входит в `BuildConfig` и может быть извлечено из APK. Для публичной поставки доступ к TMDB следует организовать через серверную часть.
3. Выполните команды из корня проекта. Для Windows используйте `gradlew.bat`. Для Linux и macOS замените `gradlew.bat` на `./gradlew`.

   ```powershell
   .\gradlew.bat testDebugUnitTest
   .\gradlew.bat assembleDebug
   .\gradlew.bat connectedDebugAndroidTest
   ```

   Debug APK появится в `app/build/outputs/apk/debug/app-debug.apk`. Для `connectedDebugAndroidTest` требуется запущенный эмулятор или подключённое устройство. Инструментальные тесты используют настоящую базу Room и управляемый тестовый сетевой источник. Токен для них не нужен.

## Как проверить офлайн-режим

1. С настроенным токеном откройте каталог, выполните поиск и откройте карточку. Для сериала откройте «Прогресс по сезонам» и нажмите «Показать серии», если хотите проверить кэш эпизодов.
2. Установите статус или оценку и убедитесь, что произведение появилось в коллекции. При необходимости отметьте просмотр фильма либо заполните прогресс завершённого сериала и подтвердите его просмотр.
3. Полностью закройте приложение, отключите Wi-Fi и мобильные данные и откройте приложение снова. Откройте тот же каталог, выполните тот же запрос и откройте сохранённую карточку. Проверьте коллекцию и статистику.
4. Нажмите «Обновить». Сообщение о сети появится рядом с сохранёнными данными. Незнакомый запрос покажет ошибку с кнопкой повтора. Восстановите подключение и повторите запрос.

## Слой данных

`data/remote` содержит Retrofit, JSON DTO и маппинг TMDB. `data/local` хранит метаданные, выдачи и пользовательские данные в Room. `data/repository` управляет кэшем и транзакциями. `di` подключает единый Repository через контейнер приложения. UI получает данные через ViewModel и `StateFlow`. Выбор темы сохраняется в SharedPreferences. [Контракт данных](docs/ANDROID_DATA_CONTRACT.md)

Приложение использует данные и изображения [The Movie Database](https://www.themoviedb.org). This product uses the TMDB API but is not endorsed or certified by TMDB. [Атрибуция TMDB](https://developer.themoviedb.org/docs/faq) · [Условия использования API](https://www.themoviedb.org/api-terms-of-use)

Исходный проект на TypeScript использован для сверки моделей и поведения дневника. [Vladbazy/MovieDiary](https://github.com/Vladbazy/MovieDiary)

Логотип TMDB (Travis Bell) преобразован из официального SVG в Android VectorDrawable с сохранением рисунка, пропорций и цветов. [Источник логотипа](https://www.themoviedb.org/about/logos-attribution) · [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/)
