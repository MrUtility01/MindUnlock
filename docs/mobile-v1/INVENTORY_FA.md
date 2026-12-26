# موجودی کد و مسیرهای خواندن اندروید

این گزارش از سورس با فرمان `python3 -B android/ci/mobile_inventory.py --write` ساخته می‌شود. تحلیل متنی است. محل فراخوانی غیرمستقیم، هزینهٔ اجرای SQL و مصرف رم نیاز به آزمون جدا دارند.

تعداد فایل‌های Kotlin در برنامه 95 و در آزمون 47 است. 26 صفحهٔ متصل به ناوبری، 24 رابط DAO و 130 متد خواندن Room دیده شد. 25 متد فهرستی حد عددی SQL ندارند. این تعداد خواندن‌های پشتیبان و همگام‌سازی را هم شامل می‌شود.

فهرست ثابت با ۵۱۱۰ شناسهٔ یکتا بازسازی شد. هش ترتیب و والدها `8a83855a041711bc46bbe02cd57992d80583a6cce75051cf6ab7f197ff7ba7ee` است.

## مسیرها و صفحه‌ها

| صفحه | مسیرها | فایل |
|---|---|---|
| AboutScreen | about | MainActivity.kt |
| BackupRestoreScreen | backup | BackupRestoreScreen.kt |
| BookmarksScreen | bookmarks | ui/StudyScreens.kt |
| ChapterContentScreen | chapter | ui/ContentBrowser.kt |
| DashboardScreen | home | ui/DashboardScreen.kt |
| FlashcardsScreen | flashcards, review | ui/StudyScreens.kt |
| GitHubBrowserScreen | github | ui/GitHubBrowserScreen.kt |
| GrowthPathScreen | بدون مسیر مستقیم | GrowthPathScreen.kt |
| JournalScreen | journal | JournalScreen.kt |
| KnowledgeArchiveScreen | archive | ui/ContentBrowser.kt |
| LabsScreen | labs | ui/StudyScreens.kt |
| LaterTopicsScreen | later | LaterTopicsScreen.kt |
| LearningEngineScreen | learning | LearningEngineScreen.kt |
| LearningProfileScreen | profile | LearningProfileScreen.kt |
| MindDumpScreen | inbox | MindDumpScreen.kt |
| MindMapScreen | mindmap | MindMapScreen.kt |
| MobileLibraryScreen | library, libraryCases, libraryCommands, libraryExam, libraryLabs, libraryTips, scenarios | library/MobileLibraryScreen.kt |
| MoreScreen | more | MainActivity.kt |
| NotesScreen | notes | ui/StudyScreens.kt |
| PlannerScreen | planner | ui/StudyScreens.kt |
| ProgressScreen | progress | ui/StudyScreens.kt |
| QuickReferenceScreen | بدون مسیر مستقیم | QuickReferenceScreen.kt |
| QuizScreen | exam, quiz | ui/StudyScreens.kt |
| ReaderScreen | reader | ui/StudyScreens.kt |
| ReferenceImportScreen | بدون مسیر مستقیم | reference/ReferenceImportScreen.kt |
| ReferencePracticeScreen | بدون مسیر مستقیم | reference/ReferencePracticeScreen.kt |
| ReferenceScreen | reference, topicReferences | reference/ReferenceScreen.kt |
| RoadmapCatalogScreen | courses, growth, subject | ui/RoadmapCatalogScreen.kt |
| SettingsScreen | settings | ui/StudyScreens.kt |
| SyncScreen | sync | ui/StudyScreens.kt |

## خواندن‌های Room

ستون جدول، اولین FROM است. پرس‌وجوهای چندجدولی در فایل مرجع درج شده‌اند. عدد نشان‌دهندهٔ حداکثر ردیف خروجی است. پارامتر را فراخواننده می‌فرستد.

| رابط | متد | جدول | سقف | شیوه |
|---|---|---|---|---|
| BackupPagesDao | bookmarks | bookmarks | 10 | suspend |
| BackupPagesDao | journalEntries | journal_entries | 10 | suspend |
| BackupPagesDao | labQuestionResponses | lab_question_responses | 10 | suspend |
| BackupPagesDao | labStepProgress | lab_step_progress | 10 | suspend |
| BackupPagesDao | laterTopics | later_topics | 10 | suspend |
| BackupPagesDao | learningProfile | learning_profile | 10 | suspend |
| BackupPagesDao | learningSessionFeedback | learning_session_feedback | 10 | suspend |
| BackupPagesDao | learningSessions | learning_sessions | 10 | suspend |
| BackupPagesDao | learningStageProgress | learning_stage_progress | 10 | suspend |
| BackupPagesDao | mindDump | mind_dump | 10 | suspend |
| BackupPagesDao | mindMapEdges | mind_map_edges | 10 | suspend |
| BackupPagesDao | mindMapNodes | mind_map_nodes | 10 | suspend |
| BackupPagesDao | notes | notes | 10 | suspend |
| BackupPagesDao | progress | progress | 10 | suspend |
| BackupPagesDao | recordCount | progress | تکی یا تجمیع | suspend |
| BackupPagesDao | tasks | study_tasks | 10 | suspend |
| BookmarkDao | exists | bookmarks | تکی یا تجمیع | suspend |
| BookmarkDao | getAll | bookmarks | بدون حد SQL | suspend |
| BookmarkDao | libraryBookmarkPage | bookmarks | 100 | suspend |
| BookmarkDao | observeAll | bookmarks | بدون حد SQL | Flow |
| BookmarkDao | observeMarked | bookmarks | تکی یا تجمیع | Flow |
| ChapterDao | bundlePage | chapters | 20 | suspend |
| ChapterDao | firstBundleTitle | chapters | تکی یا تجمیع | suspend |
| ChapterDao | get | chapters | تکی یا تجمیع | suspend |
| ChapterDao | isCurrent | chapters | تکی یا تجمیع | suspend |
| ChapterDao | observeAvailableRoadmapIds | chapters | 50 | Flow |
| ChapterDao | observeHeader | chapters | تکی یا تجمیع | Flow |
| ChapterDao | observeRoadmapCount | chapters | تکی یا تجمیع | Flow |
| ContentItemDao | fingerprintPage | content_items | 10 | suspend |
| ContentItemDao | get | content_items | تکی یا تجمیع | suspend |
| ContentItemDao | getByUids | content_items | 50 | suspend |
| ContentItemDao | observe | content_items | تکی یا تجمیع | Flow |
| ContentItemDao | observeReader | content_items | تکی یا تجمیع | Flow |
| ContentItemDao | observeSearchPage | content_items | ۳۱، RawQuery | Flow |
| ContentItemDao | verifiedChapterId | content_items | تکی یا تجمیع | suspend |
| DashboardDao | activeTopic | later_topics | تکی یا تجمیع | suspend |
| DashboardDao | awaitingFeedback | learning_sessions | تکی یا تجمیع | suspend |
| DashboardDao | completed | learning_sessions | 5 | suspend |
| DashboardDao | counts | mind_dump | تکی یا تجمیع | suspend |
| DashboardDao | latest | learning_sessions | تکی یا تجمیع | suspend |
| DashboardDao | reflection | learning_session_feedback | تکی یا تجمیع | suspend |
| DashboardDao | tasks | study_tasks | 3 | suspend |
| JournalEntryDao | findBySourceMindDumpId | journal_entries | تکی یا تجمیع | suspend |
| JournalEntryDao | getAll | journal_entries | بدون حد SQL | suspend |
| JournalEntryDao | getById | journal_entries | تکی یا تجمیع | suspend |
| JournalEntryDao | observeAll | journal_entries | بدون حد SQL | Flow |
| JournalEntryDao | searchMindMapSources | journal_entries | پارامتر | suspend |
| LabPagesDao | answers | lab_question_responses | 5 | Flow |
| LabPagesDao | counts | lab_step_progress | تکی یا تجمیع | Flow |
| LabPagesDao | visibleChecks | lab_step_progress | 15 | Flow |
| LabQuestionResponseDao | getAll | lab_question_responses | بدون حد SQL | suspend |
| LabQuestionResponseDao | observeByItem | lab_question_responses | بدون حد SQL | Flow |
| LabQuestionResponseDao | observeLibraryAnswer | lab_question_responses | تکی یا تجمیع | Flow |
| LabStepProgressDao | getAll | lab_step_progress | بدون حد SQL | suspend |
| LabStepProgressDao | observeByItem | lab_step_progress | بدون حد SQL | Flow |
| LaterTopicDao | getAll | later_topics | بدون حد SQL | suspend |
| LaterTopicDao | observeAll | later_topics | بدون حد SQL | Flow |
| LaterTopicDao | searchMindMapSources | later_topics | پارامتر | suspend |
| LearningProfileDao | get | learning_profile | تکی یا تجمیع | suspend |
| LearningProfileDao | observe | learning_profile | تکی یا تجمیع | Flow |
| LearningSessionDao | getActive | learning_sessions | تکی یا تجمیع | suspend |
| LearningSessionDao | getAll | learning_sessions | بدون حد SQL | suspend |
| LearningSessionDao | observeActive | learning_sessions | تکی یا تجمیع | Flow |
| LearningSessionDao | observeAll | learning_sessions | بدون حد SQL | Flow |
| LearningSessionFeedbackDao | get | learning_session_feedback | تکی یا تجمیع | suspend |
| LearningSessionFeedbackDao | getAll | learning_session_feedback | بدون حد SQL | suspend |
| LearningSessionFeedbackDao | observeAll | learning_session_feedback | بدون حد SQL | Flow |
| LearningStageProgressDao | getAll | learning_stage_progress | بدون حد SQL | suspend |
| LearningStageProgressDao | observeByChapter | learning_stage_progress | 9 | Flow |
| MediaCacheDao | observePath | media_cache | تکی یا تجمیع | Flow |
| MindDumpDao | getAll | mind_dump | بدون حد SQL | suspend |
| MindDumpDao | getById | mind_dump | تکی یا تجمیع | suspend |
| MindDumpDao | getByLinkedTaskId | mind_dump | تکی یا تجمیع | suspend |
| MindDumpDao | getLaterTopicById | later_topics | تکی یا تجمیع | suspend |
| MindDumpDao | getLaterTopicBySourceMindDumpId | later_topics | تکی یا تجمیع | suspend |
| MindDumpDao | getLinkedTask | study_tasks | تکی یا تجمیع | suspend |
| MindDumpDao | getTaskBySourceMindDumpId | study_tasks | تکی یا تجمیع | suspend |
| MindDumpDao | observeAll | mind_dump | بدون حد SQL | Flow |
| MindDumpDao | searchMindMapSources | mind_dump | پارامتر | suspend |
| MindMapDao | findBySource | mind_map_nodes | تکی یا تجمیع | suspend |
| MindMapDao | getAllEdges | mind_map_edges | بدون حد SQL | suspend |
| MindMapDao | getAllNodes | mind_map_nodes | بدون حد SQL | suspend |
| MindMapDao | nodeExists | mind_map_nodes | تکی یا تجمیع | suspend |
| NoteDao | findBySourceMindDumpId | notes | تکی یا تجمیع | suspend |
| NoteDao | getAll | notes | بدون حد SQL | suspend |
| NoteDao | getById | notes | تکی یا تجمیع | suspend |
| NoteDao | observeAll | notes | بدون حد SQL | Flow |
| NoteDao | observeLibraryNotes | notes | 100 | Flow |
| NoteDao | personalPage | notes | 6 | Flow |
| NoteDao | searchMindMapSources | notes | پارامتر | suspend |
| PersonalPagesDao | endpoints | mind_map_nodes | 2 | Flow |
| PersonalPagesDao | exportCount | notes | تکی یا تجمیع | suspend |
| PersonalPagesDao | exportNotes | notes | 10 | suspend |
| PersonalPagesDao | focus | study_tasks | 3 | Flow |
| PersonalPagesDao | graphCounts | mind_map_edges | تکی یا تجمیع | Flow |
| PersonalPagesDao | graphEdges | mind_map_edges | 49 | Flow |
| PersonalPagesDao | graphNodes | mind_map_nodes | 16 | Flow |
| PersonalPagesDao | inbox | mind_dump | 11 | Flow |
| PersonalPagesDao | inboxCounts | mind_dump | تکی یا تجمیع | Flow |
| PersonalPagesDao | journal | journal_entries | 11 | Flow |
| PersonalPagesDao | nodeChoices | mind_map_nodes | 11 | Flow |
| PersonalPagesDao | noteCount | notes | تکی یا تجمیع | Flow |
| PersonalPagesDao | notes | notes | 11 | Flow |
| PersonalPagesDao | plannerCounts | study_tasks | تکی یا تجمیع | Flow |
| PersonalPagesDao | relations | mind_map_edges | 11 | Flow |
| PersonalPagesDao | tasks | study_tasks | 11 | Flow |
| PersonalPagesDao | topics | later_topics | 11 | Flow |
| ProgressDao | get | progress | تکی یا تجمیع | suspend |
| ProgressDao | getAll | progress | بدون حد SQL | suspend |
| ProgressDao | observeAll | progress | بدون حد SQL | Flow |
| ProgressDao | observeItem | progress | تکی یا تجمیع | Flow |
| ProgressDao | observeReadPage | progress | 30 | Flow |
| ReferenceDao | counts | reference_cards | 50 | Flow |
| ReferenceDao | detail | reference_cards | تکی یا تجمیع | suspend |
| ReferenceDao | identities | reference_cards | 40 | suspend |
| ReferenceDao | observeCount | reference_cards | تکی یا تجمیع | Flow |
| ReferenceDao | present | reference_cards | 50 | suspend |
| ReferenceDao | referencePage | reference_cards | ۳۱، RawQuery | suspend |
| ReferenceDao | title | reference_cards | تکی یا تجمیع | suspend |
| ServerConfigDao | get | server_config | تکی یا تجمیع | suspend |
| StudyTaskDao | findBySourceMindDumpId | study_tasks | تکی یا تجمیع | suspend |
| StudyTaskDao | getAll | study_tasks | بدون حد SQL | suspend |
| StudyTaskDao | getById | study_tasks | تکی یا تجمیع | suspend |
| StudyTaskDao | observeAll | study_tasks | بدون حد SQL | Flow |
| StudyTaskDao | searchMindMapSources | study_tasks | پارامتر | suspend |
| SyncJournalDao | count | sync_pending | تکی یا تجمیع | suspend |
| SyncJournalDao | observeSummary | sync_pending | تکی یا تجمیع | Flow |
| SyncJournalDao | pendingPage | sync_pending | 40 | suspend |
| SyncJournalDao | referenced | media_cache | تکی یا تجمیع | suspend |
| SyncJournalDao | stagedPage | sync_staged | 32 | suspend |

## سایر متدها، نوشتن و تراکنش‌ها

| رابط | متدها |
|---|---|
| BackupPagesDao | — |
| BookmarkDao | addIfAbsent, delete, deleteAll, upsert, upsertAll |
| ChapterDao | upsert |
| ContentItemDao | deleteForChapter, firstCollision, insertClassified, upsertAll |
| DashboardDao | — |
| JournalEntryDao | delete, deleteAll, insert, insertFromMindDump, update, upsertAll |
| LabPagesDao | completeIfReady, reopen |
| LabQuestionResponseDao | delete, deleteAll, upsert, upsertAll |
| LabStepProgressDao | delete, deleteAll, upsert, upsertAll |
| LaterTopicDao | delete, deleteAll, insert, update, updateStatus, upsertAll |
| LearningProfileDao | deleteAll, upsert |
| LearningSessionDao | deleteAll, finish, insert, pause, resume, startIfNone, upsertAll |
| LearningSessionFeedbackDao | delete, deleteAll, upsert, upsertAll |
| LearningStageProgressDao | delete, deleteAll, deleteFromIndex, upsert, upsertAll |
| MediaCacheDao | upsert |
| MindDumpDao | convertToLaterTopic, convertToTask, delete, deleteAll, deleteLaterTopic, insert, insertLaterTopic, insertTask, restoreToInbox, returnLaterTopicToInbox, updateContent, updateContentAndCategory, updateStatus, upsertAll |
| MindMapDao | connect, createLinkedNode, deleteAllEdges, deleteAllNodes, deleteEdge, deleteNode, insertEdge, insertLinkedNode, insertNode, updateNode |
| NoteDao | delete, deleteAll, insertFromMindDump, upsert, upsertAll |
| PersonalPagesDao | editNode, editNote |
| ProgressDao | complete, createIfAbsent, deleteAll, markOpened, markRead, recordAnswer, updateOpened, upsert, upsertAll |
| ReferenceDao | insert |
| ServerConfigDao | upsert |
| StudyTaskDao | delete, deleteAll, upsert, upsertAll |
| SyncJournalDao | enqueue, finish, forget, release, reserve |

## خواندن‌های مشترک دو پایگاه

StudyReadDao در هر بار اجرا از اتصال جدا و کوتاه‌عمر استفاده می‌کند. مسیرهای فایل با پارامتر متصل می‌شوند. query_only و محدودیت حداکثر ۵۰ ردیف برقرار است. جدول زیر ثابت‌های SQL از جمله زیرپرس‌وجوها را بررسی می‌کند. شمارش‌های تکی درون‌خطی و SQL پویا در آزمون‌های میزبان و Room پوشش جدا دارند.

| فایل | نام | سقف صریح |
|---|---|---|
| data/local/DashboardDao.kt | TOTALS | تجمیع یا زیرپرس‌وجو |
| data/local/DashboardDao.kt | DUE | تجمیع یا زیرپرس‌وجو |
| data/local/DashboardDao.kt | LAST_READ | 1 |
| data/local/DashboardDao.kt | CHAPTER | 1 |
| data/local/DashboardDao.kt | CHAPTER_PROGRESS | تجمیع یا زیرپرس‌وجو |
| data/repository/LearningRepository.kt | SELECTED | 1 |
| data/repository/LearningRepository.kt | NEXT | 1 |
| data/repository/LearningRepository.kt | LIST | 31 |
| data/repository/LearningRepository.kt | TOPIC_COUNT | تجمیع یا زیرپرس‌وجو |
| data/repository/LearningRepository.kt | TOPICS | 5 |
| data/repository/ProgressRepository.kt | RECORDS | تجمیع یا زیرپرس‌وجو |
| data/repository/ProgressRepository.kt | TOTALS | تجمیع یا زیرپرس‌وجو |
| data/repository/ProgressRepository.kt | CHAPTERS | 21 |
| data/repository/ProgressRepository.kt | CHANGED | تجمیع یا زیرپرس‌وجو |
| data/repository/ProgressRepository.kt | TASKS | تجمیع یا زیرپرس‌وجو |
| data/repository/ProgressRepository.kt | SESSION_STATS | تجمیع یا زیرپرس‌وجو |
| data/repository/StudyPagesRepository.kt | BOOKMARKS | 31 |
| data/repository/StudyPagesRepository.kt | LAB_TOTALS | تجمیع یا زیرپرس‌وجو |
| data/repository/StudyPagesRepository.kt | LABS | 31 |
| data/repository/StudyPagesRepository.kt | PROJECTS | 6 |
| data/repository/StudyQueueRepository.kt | QUEUE_COUNTS | تجمیع یا زیرپرس‌وجو |
| data/repository/StudyQueueRepository.kt | NEXT_REVIEW | 1 |
| data/repository/StudyQueueRepository.kt | AT_INDEX | 1 |

## نقاط بررسی دستی در کد فعال و مسیرهای پشتیبان

این جدول تطبیق ایستا با مشاهدهٔ فهرست بدون سقف، خواندن کامل، یا فراخوانی با ورودی فهرستی است. متدهای بی‌مصرف هم در جدول DAO ثبت شده‌اند.

| فایل | تابع | فراخوانی |
|---|---|---|
| MindMapScreen.kt | MindMapScreen | mindDumpDao().searchMindMapSources |
| MindMapScreen.kt | MindMapScreen | noteDao().searchMindMapSources |
| MindMapScreen.kt | MindMapScreen | studyTaskDao().searchMindMapSources |
| MindMapScreen.kt | MindMapScreen | laterTopicDao().searchMindMapSources |
| MindMapScreen.kt | MindMapScreen | journalEntryDao().searchMindMapSources |

## اندازهٔ فایل‌ها و وابستگی‌های مستقیم

| فایل Kotlin برنامه | بایت | خط |
|---|---:|---:|
| ui/StudyScreens.kt | 159803 | 2522 |
| GrowthPathScreen.kt | 53635 | 202 |
| library/MobileLibraryScreen.kt | 46698 | 791 |
| data/remote/GitHubContentSyncRepository.kt | 39483 | 712 |
| MainActivity.kt | 38196 | 620 |
| data/local/UserDatabase.kt | 34581 | 563 |
| MindMapScreen.kt | 32436 | 547 |
| LearningEngineScreen.kt | 30710 | 484 |
| library/MobileLibraryStore.kt | 30017 | 471 |
| ui/DashboardScreen.kt | 23419 | 350 |
| data/repository/SyncRepository.kt | 22684 | 457 |
| MindDumpScreen.kt | 22652 | 425 |
| QuickReference.kt | 19696 | 72 |
| UserDataBackupCodec.kt | 19657 | 285 |
| LaterTopicsScreen.kt | 19330 | 349 |
| LearningProfileScreen.kt | 18115 | 261 |
| reference/ReferenceScreen.kt | 17272 | 306 |
| BackupRestoreScreen.kt | 16751 | 269 |
| ui/GitHubBrowserScreen.kt | 15550 | 256 |
| JournalScreen.kt | 15474 | 257 |
| ui/GitHubAuthCard.kt | 14689 | 241 |
| data/remote/GitHubDeviceAuth.kt | 13461 | 287 |
| reference/ReferencePracticeScreen.kt | 12474 | 227 |
| data/remote/GitHubWriteRepository.kt | 11601 | 215 |
| library/ScenarioShelf.kt | 11230 | 187 |
| ui/GitHubContentSyncCard.kt | 11146 | 197 |
| data/remote/GitHubPublicRepository.kt | 10964 | 216 |
| reference/ReferenceCodec.kt | 10890 | 210 |
| reference/ReferenceImportScreen.kt | 10267 | 172 |
| LearningAnalytics.kt | 10234 | 232 |
| ui/RoadmapCatalogScreen.kt | 9946 | 182 |
| UserDataBackupManager.kt | 9869 | 191 |
| QuickReferenceScreen.kt | 9558 | 133 |
| data/local/MindDumpWorkflow.kt | 9085 | 173 |
| CrashDiagnostics.kt | 8553 | 199 |
| data/local/Entities.kt | 8517 | 240 |
| reference/ReferenceLearning.kt | 8214 | 175 |
| ui/ContentBrowser.kt | 7664 | 121 |
| data/local/ContentSearch.kt | 7606 | 144 |
| reference/ReferenceStore.kt | 7238 | 140 |
| data/repository/ProgressRepository.kt | 7107 | 122 |
| data/repository/SyncJson.kt | 7105 | 128 |
| data/local/AppDatabase.kt | 6710 | 167 |
| PersianDate.kt | 6627 | 161 |
| StartupRecoveryActivity.kt | 6536 | 149 |
| data/repository/SyncRecovery.kt | 6418 | 127 |
| data/local/PersonalPagesDao.kt | 6114 | 127 |
| data/local/LegacyDatabaseMigrator.kt | 5619 | 98 |
| data/repository/WindowsSyncV2.kt | 5163 | 84 |
| BackupSnapshot.kt | 5136 | 89 |
| UserDataMarkdownExporter.kt | 4985 | 50 |
| LearningPathPolicy.kt | 4848 | 132 |
| data/repository/LearningRepository.kt | 4787 | 82 |
| data/repository/StudyPagesRepository.kt | 4723 | 75 |
| data/repository/SyncImages.kt | 4689 | 86 |
| data/local/DashboardDao.kt | 4614 | 95 |
| RoadmapCatalog.kt | 4184 | 68 |
| data/repository/StudyQueueRepository.kt | 4025 | 85 |
| data/local/BackupPagesDao.kt | 3991 | 72 |
| ui/ReaderGallery.kt | 3812 | 78 |
| LabScenarioMetadata.kt | 3784 | 77 |
| data/repository/DashboardRepository.kt | 3684 | 71 |
| data/repository/NoteFiles.kt | 3663 | 77 |
| data/local/StudyReadDao.kt | 3637 | 77 |
| data/local/ReaderMedia.kt | 3599 | 70 |
| data/remote/GitHubRepositorySettings.kt | 3465 | 68 |
| ui/GitHubRepositorySettingsCard.kt | 3428 | 54 |
| reference/CommandActions.kt | 3113 | 66 |
| StartupTemporaryCleanup.kt | 2991 | 75 |
| data/local/ReferenceDao.kt | 2975 | 73 |
| ui/theme/Theme.kt | 2875 | 76 |
| data/remote/LocalFingerprint.kt | 2764 | 63 |
| PlannerPolicy.kt | 2731 | 69 |
| data/local/LabPagesDao.kt | 2697 | 64 |
| LearningStagePolicy.kt | 2552 | 39 |
| MobileIcons.kt | 2541 | 84 |
| data/local/SyncJournalDao.kt | 2426 | 69 |
| data/local/ContentMigration.kt | 2280 | 44 |
| data/repository/SyncEndpointPolicy.kt | 1892 | 43 |
| ReviewPolicy.kt | 1833 | 41 |
| AppLock.kt | 1787 | 35 |
| StorageUsage.kt | 1769 | 43 |
| ui/StudyState.kt | 1761 | 39 |
| ui/ReaderPosition.kt | 1713 | 44 |
| StudyReminderReceiver.kt | 1696 | 37 |
| DownloadAuditLog.kt | 1660 | 40 |
| data/model/SyncModels.kt | 1498 | 53 |
| data/remote/SyncApi.kt | 1317 | 41 |
| ReviewScheduler.kt | 1199 | 36 |
| data/repository/SyncCall.kt | 1182 | 37 |
| BoundedInput.kt | 1053 | 35 |
| LearningPersonalTopicPolicy.kt | 906 | 25 |
| data/local/MindDumpTaskMapper.kt | 716 | 21 |
| MindUnlockApp.kt | 548 | 19 |
| LearningPersonalization.kt | 177 | 4 |

نسخهٔ افزونه‌ها از Gradle ریشه و وابستگی‌های مستقیم از ماژول app استخراج می‌شوند. فهرست کامل بسته‌های ترانزیتی در این بخش محاسبه نمی‌شود.

- `id("com.android.application") version "8.7.2" apply false`
- `id("org.jetbrains.kotlin.android") version "2.0.21" apply false`
- `id("org.jetbrains.kotlin.plugin.compose") version "2.0.21" apply false`
- `id("com.google.devtools.ksp") version "2.0.21-1.0.25" apply false`
- `val composeBom = platform("androidx.compose:compose-bom:2024.10.01")`
- `implementation(composeBom)`
- `androidTestImplementation(composeBom)`
- `implementation("androidx.core:core-ktx:1.15.0")`
- `implementation("androidx.activity:activity-compose:1.9.3")`
- `implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")`
- `implementation("androidx.compose.ui:ui")`
- `implementation("androidx.compose.material3:material3")`
- `implementation("androidx.compose.material:material-icons-core")`
- `implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")`
- `implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")`
- `implementation("androidx.room:room-runtime:2.6.1")`
- `implementation("androidx.room:room-ktx:2.6.1")`
- `ksp("androidx.room:room-compiler:2.6.1")`
- `implementation("com.squareup.okhttp3:okhttp:4.12.0")`
- `implementation("com.squareup.retrofit2:retrofit:2.11.0")`
- `implementation("com.squareup.retrofit2:converter-gson:2.11.0")`
- `implementation("com.google.code.gson:gson:2.11.0")`
- `implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")`
- `testImplementation(composeBom)`
- `testImplementation("androidx.compose.ui:ui-test-junit4")`
- `testImplementation("junit:junit:4.13.2")`
- `testImplementation("org.robolectric:robolectric:4.14.1")`

## کنترل خودکار

- `android-lite-review.yml`
