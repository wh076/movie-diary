# Контракт данных MovieDiary для Android

Один экземпляр `DiaryRepository` передаётся в параметр `repository` функции `MovieDiaryNavHost`. Он обслуживает каталог, карточку, главную, коллекцию и статистику. Профиль хранит режим темы в состоянии Activity. Retrofit DTO и Room Entity преобразуются в описанные ниже модели на стороне Repository.

## Интерфейсы

```kotlin
fun interface CatalogSource {
    suspend fun loadCatalog(query: String): List<MediaSummary>
}

fun interface DetailsSource {
    suspend fun loadDetails(key: MediaKey): MediaDetails
}

interface PersonalDetailsActions {
    suspend fun setRating(key: MediaKey, rating: Int?): MediaDetails
    suspend fun setStatus(key: MediaKey, status: WatchStatus): MediaDetails
}

interface DiaryRepository : CatalogSource, DetailsSource, PersonalDetailsActions {
    fun observeDiary(): Flow<DiarySnapshot>
    suspend fun refreshDiary()
}
```

- `loadCatalog` принимает обрезанный поисковый запрос. Пустая строка означает стандартную выдачу каталога. Пустой список означает успешную загрузку без результатов. Фильтр по типу применяется в Android.
- `loadDetails` возвращает карточку с тем же `MediaKey`. Для отсутствующей карточки выбрасывается исключение.
- `setRating` принимает целое число от 1 до 10 или `null` для снятия оценки. `setStatus` принимает одно из шести значений. Оба метода возвращают полную карточку из подтверждённого состояния хранилища, включая изменения связанных полей и прогресса.
- `observeDiary` возвращает `Flow` без `suspend` у метода. Каждый подписчик получает актуальный снимок и затем изменения. Допустим снимок с пустыми коллекциями. Завершение потока до первого снимка считается ошибкой загрузки. Уже выданные коллекции и списки следует считать неизменяемыми.
- `refreshDiary` обновляет доступные данные и ожидает завершения операции. После неё главная заново подписывается на поток. Уже активные подписчики также получают обновлённый снимок.

Методы чтения и записи должны поддерживать отмену. Ошибку чтения, записи или обновления передавайте исключением. Для `Flow` ошибка передаётся исключением при сборе. `CancellationException` пробрасывается как отмена. Успешный результат операции записи возвращается после фиксации данных. Если операция не зафиксирована, она должна выбросить исключение. Для записи и получения результирующей проекции используйте согласованное состояние, чтобы уже выполненную запись не пришлось повторять из-за отдельного запроса за карточкой.

## Модели

Типы с `?` допускают `null`. Остальные поля обязательны по смыслу. Значения по умолчанию ниже соответствуют Kotlin.

| Модель | Поля |
|---|---|
| `MediaKey` | `id: String`, `type: MediaType`. Непустой стабильный ID Repository, одинаковый для каталога, карточки, коллекции, истории и прогресса. |
| `MediaSummary` | `key: MediaKey`, `title: String`, `year: Int? = null`, `posterUrl: String? = null`, `tmdbRating: Double? = null`. Для сериала `year` — год начала. Для постера нужен полный URL. |
| `MediaDetails` | `summary: MediaSummary`, `originalTitle: String? = null`, `overview: String? = null`, `genres: List<String> = emptyList()`, `runtimeMinutes: Int? = null`, `series: SeriesDetails? = null`, `personalRating: Int? = null`, `status: WatchStatus? = null`. Жанры здесь передаются как подписи. Для фильма `series = null`. У произведения вне коллекции статус отсутствует. |
| `SeriesDetails` | `seasonCount: Int? = null`, `episodeCount: Int? = null`, `seasonsProgress: List<SeasonProgress>? = null`. `episodeCount` учитывает основные сезоны. |
| `SeasonProgress` | `seasonNumber: Int`, `watchedCount: Int`. Проекция для карточки, согласованная с `DiarySeason`. |
| `DiarySnapshot` | `collection: List<DiaryEntry>`, `history: List<WatchEvent>`, `seasons: Map<MediaKey, List<DiarySeason>>`. Содержит активные данные без удалённых записей. |
| `DiaryEntry` | `title: DiaryTitle`, `status: WatchStatus`, `rating: Int?`. Одна активная запись на ключ. |
| `DiaryTitle` | `summary: MediaSummary`, `genres: List<DiaryGenre> = emptyList()`, `runtimeMinutes: Int? = null`, `averageEpisodeMinutes: Int? = null`, `episodeCount: Int? = null`, `seriesStatus: SeriesStatus = SeriesStatus.UNKNOWN`. Длительность в минутах. `episodeCount` учитывает основные сезоны. Используйте согласованные метаданные в коллекции и истории. |
| `DiaryGenre` | `id: String`, `name: String`. Стабильный ID для фильтра и локализованное название. |
| `DiarySeason` | `number: Int`, `episodeCount: Int?`, `watchedCount: Int`. Номера сезонов уникальны в списке произведения. |
| `WatchEvent` | `id: String`, `title: DiaryTitle`, `watchedAt: String?`, `precision: DatePrecision`, `isRewatch: Boolean`, `rating: Int?`. ID события уникален. `rating` — оценка на момент просмотра. |

`MediaType` имеет `MOVIE("movie", label: Int)` и `TV("tv", label: Int)`, где `routeValue: String` используется в навигации. В TypeScript внутренний ID строковый, а TMDB ID — отдельное необязательное поле. Храните соответствие между внешними ID и внутренним ключом на стороне Repository. ID фильма и сериала с одинаковым внешним числом относятся к разным типам.

`WatchStatus(value: String, label: Int)` содержит `WATCHING → watching`, `REWATCHING → rewatching`, `COMPLETED → completed`, `PLANNED → planned`, `DROPPED → dropped`, `NOT_STARTED → not_started`. `label` в обоих перечислениях — Android-ресурс строки. `SeriesStatus` содержит `ONGOING`, `ENDED`, `CANCELLED`, `UNKNOWN`.

| `DatePrecision` | `watchedAt` |
|---|---|
| `DAY` | `YYYY-MM-DD` |
| `MONTH` | `YYYY-MM` |
| `YEAR` | `YYYY` |
| `UNKNOWN` | `null` |

Даты — календарные, с ведущими нулями. Месячный отчёт принимает `DAY` и `MONTH`, годовой также принимает `YEAR`. Повторы исключаются из обоих отчётов, но учитываются в общем числе повторов и времени просмотра. Неизвестные оценки и длительности передаются как `null`.

## Сохранение и обновление экранов

- Статус и оценка относятся к одной пользовательской записи с тем же ключом. Повтор выбора уже установленного статуса в текущей карточке не вызывает запись. Повторный выбор текущей оценки отправляет `null`. После успешной записи карточка использует возвращённый `MediaDetails`. Главная, коллекция и статистика получают следующий снимок через `observeDiary`.
- Прогресс хранится числом первых просмотренных эпизодов сезона. Для известных сезонов без просмотров передавайте ноль. Если прогресс недоступен, ключ в `DiarySnapshot.seasons` отсутствует и `SeriesDetails.seasonsProgress` равен `null`. Сезон 0 отображается как спецвыпуски и исключается из общего прогресса и статистики.
- История состоит из отдельных событий реального просмотра. По правилам исходного проекта событие фильма связано с отметкой просмотра, событие сериала — с подтверждённым завершением закончившегося или отменённого сериала. Подтверждённый повтор получает `isRewatch = true`. Изменение оценки и запланированный статус сами по себе не создают просмотр. Текущий Android-контракт читает историю и прогресс из снимка. Отдельных операций записи событий, ввода даты, подтверждения повтора или редактирования сезона пока нет. Не выводите эти действия из общего `setStatus` для случаев, где нужно отдельное подтверждение.
- Если действие меняет связанные данные, сохраняйте их согласованно. При ошибке карточка оставляет предыдущие значения, а экраны чтения предлагают повторить загрузку.
