package com.ai.aiwriting.novel.chapter.service;

import com.ai.aiwriting.common.exception.BizException;
import com.ai.aiwriting.common.exception.CommonErrorCode;
import com.ai.aiwriting.novel.common.enums.ContentStatus;
import com.ai.aiwriting.novel.common.exception.ChapterErrorCode;
import com.ai.aiwriting.novel.chapter.mapper.ChapterMapper;
import com.ai.aiwriting.novel.chapter.pojo.dto.ChapterLayout;
import com.ai.aiwriting.novel.chapter.pojo.dto.CreateChapterRequest;
import com.ai.aiwriting.novel.chapter.pojo.dto.UpdateChapterRequest;
import com.ai.aiwriting.novel.chapter.pojo.po.Chapter;
import com.ai.aiwriting.novel.chapter.pojo.po.Volume;
import com.ai.aiwriting.novel.chapter.pojo.vo.ChapterView;
import com.ai.aiwriting.novel.project.pojo.po.Novel;
import com.ai.aiwriting.novel.project.service.NovelService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ChapterService {
    private final ChapterMapper chapters;
    private final NovelService novels;
    private final VolumeService volumeService;

    private Chapter chapter(Long novelId, Long chapterId) {
        Chapter chapter = chapters.selectActiveChapter(novelId, chapterId);
        if (chapter == null)
            throw new BizException(CommonErrorCode.NOT_FOUND);
        return chapter;
    }

    public List<ChapterView> list(Long userId, Long novelId) {
        novels.ownedNovel(userId, novelId, false);
        return chapters.selectActiveChapters(novelId)
                .stream()
                .map(ChapterView::from).toList();
    }

    public ChapterView detail(Long userId, Long novelId, Long chapterId) {
        novels.ownedNovel(userId, novelId, false);
        return ChapterView.from(chapter(novelId, chapterId));
    }

    @Transactional
    public ChapterView create(Long userId, Long novelId, CreateChapterRequest request) {
        Novel novel = novels.ownedNovel(userId, novelId, true);
        Volume volume = request.volumeId() == null ? null : volumeService.volume(novelId, request.volumeId());
        Chapter last = chapters.selectLastChapter(novelId);
        Chapter chapter = new Chapter();
        chapter.setNovelId(novelId);
        chapter.setTitle(request.title().trim());
        chapter.setVolumeId(request.volumeId());
        chapter.setContent("");
        chapter.setWordCount(0);
        chapter.setSortOrder(last == null ? 0L : last.getSortOrder() + 1);
        chapter.setStatus(ContentStatus.NORMAL);
        chapter.setRevision(0);
        chapter.setCreateAt(LocalDateTime.now());
        if (chapters.insert(chapter) != 1) throw new BizException(CommonErrorCode.INTERNAL_ERROR);
        if (volume != null) {
            volumeService.increaseChapterCount(volume);
        }
        novels.increaseChapterCount(novel);
        return ChapterView.from(chapter);
    }

    @Transactional
    public ChapterView update(Long userId, Long novelId, Long chapterId, UpdateChapterRequest request) {
        if (request.content().getBytes(StandardCharsets.UTF_8).length > 1_000_000)
            throw new BizException(ChapterErrorCode.CONTENT_TOO_LARGE);
        Novel novel = novels.ownedNovel(userId, novelId, true);
        Chapter current = chapter(novelId, chapterId);
        if (!current.getRevision().equals(request.revision())) throw new BizException(ChapterErrorCode.REVISION_CONFLICT);
        // 省略排版时，只有正文未变才沿用旧排版下标。
        ChapterLayout layout = request.layout() != null ? request.layout().checked(request.content())
                : request.content().equals(current.getContent() == null ? "" : current.getContent()) ? current.getLayout() : null;
        int count = (int) request.content().codePoints()
                .filter(c -> !Character.isWhitespace(c) && !Character.isSpaceChar(c)).count();
        Chapter changes = new Chapter();
        changes.setId(chapterId);
        changes.setNovelId(novelId);
        changes.setTitle(request.title().trim());
        changes.setContent(request.content());
        changes.setLayout(layout);
        changes.setWordCount(count);
        changes.setRevision(request.revision() + 1);
        changes.setUpdateAt(LocalDateTime.now());
        int updated = chapters.updateContentByRevision(changes, request.revision());

        if (updated != 1) throw new BizException(ChapterErrorCode.REVISION_CONFLICT);

        novels.adjustWordCount(novel, count - current.getWordCount());
        current.setTitle(request.title().trim());
        current.setContent(request.content());
        current.setLayout(layout);
        current.setWordCount(count);
        current.setRevision(request.revision() + 1);
        return ChapterView.from(current);
    }
}
