package com.ai.aiwriting.novel.plot.service;

import com.ai.aiwriting.common.exception.BizException;
import com.ai.aiwriting.common.exception.CommonErrorCode;
import com.ai.aiwriting.novel.common.enums.ContentStatus;
import com.ai.aiwriting.novel.common.exception.CharacterErrorCode;
import com.ai.aiwriting.novel.plot.mapper.CharacterMapper;
import com.ai.aiwriting.novel.plot.mapper.CharacterMapper.SortPosition;
import com.ai.aiwriting.novel.plot.pojo.dto.CharacterExtraField;
import com.ai.aiwriting.novel.plot.pojo.dto.CreateCharacterRequest;
import com.ai.aiwriting.novel.plot.pojo.dto.UpdateCharacterRequest;
import com.ai.aiwriting.novel.plot.pojo.dto.UpdateCharacterRequest.Field;
import com.ai.aiwriting.novel.plot.pojo.po.NovelCharacter;
import com.ai.aiwriting.novel.plot.pojo.vo.CharacterSummary;
import com.ai.aiwriting.novel.plot.pojo.vo.CharacterView;
import com.ai.aiwriting.novel.project.service.NovelService;
import com.ai.aiwriting.novel.trash.service.TrashService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** 管理小说内的人物卡查询、保存和排序，删除交由统一回收站处理。 */
@Service
@RequiredArgsConstructor
public class CharacterService {
    private static final TypeReference<List<CharacterExtraField>> EXTRA_FIELDS = new TypeReference<>() {};
    private static final int SORT_BATCH_SIZE = 500;

    private final CharacterMapper characters;
    private final NovelService novels;
    private final TrashService trash;
    private final ObjectMapper json;

    @Transactional(readOnly = true)
    public List<CharacterSummary> list(Long userId, Long novelId, String name, Integer roleType) {
        novels.ownedNovel(userId, novelId, false);
        if (roleType != null && (roleType < 0 || roleType > 3)) {
            throw new BizException(CommonErrorCode.PARAM_INVALID);
        }
        String filter = name == null || name.isBlank() ? null : name.strip();
        if (filter != null && filter.length() > 100) throw new BizException(CommonErrorCode.PARAM_INVALID);
        return characters.selectSummaries(novelId, filter, roleType).stream().map(CharacterSummary::from).toList();
    }

    @Transactional(readOnly = true)
    public CharacterView detail(Long userId, Long novelId, Long characterId) {
        novels.ownedNovel(userId, novelId, false);
        return view(activeCharacter(novelId, characterId));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public CharacterView create(Long userId, Long novelId, CreateCharacterRequest request) {
        // 在小说行锁内分配末尾排序值，避免并发创建取到同一个位置。
        novels.ownedNovel(userId, novelId, true);
        NovelCharacter card = new NovelCharacter();
        card.setNovelId(novelId);
        card.setName(requiredName(request.name()));
        card.setGender(request.gender());
        card.setAge(request.age());
        card.setRoleType(defaultRole(request.roleType()));
        card.setIdentity(request.identity());
        card.setAppearance(request.appearance());
        card.setPersonality(request.personality());
        card.setBackground(request.background());
        List<CharacterExtraField> extra = normalizeExtra(request.extra());
        card.setExtra(json.writeValueAsString(extra));
        Long lastSortOrder = characters.selectLastSortOrder(novelId);
        card.setSortOrder(lastSortOrder == null ? 0L : lastSortOrder + 1);
        card.setStatus(ContentStatus.NORMAL);
        card.setRevision(0);
        card.setCreateAt(LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS));
        if (characters.insert(card) != 1) throw new BizException(CommonErrorCode.INTERNAL_ERROR);
        return CharacterView.from(card, extra);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public CharacterView update(Long userId, Long novelId, Long characterId, UpdateCharacterRequest request) {
        novels.ownedNovel(userId, novelId, true);
        if (!request.hasChanges()) throw new BizException(CommonErrorCode.PARAM_INVALID);
        NovelCharacter card = activeCharacter(novelId, characterId);
        if (!card.getRevision().equals(request.getRevision())) {
            throw new BizException(CharacterErrorCode.REVISION_CONFLICT);
        }
        if (request.includes(Field.NAME)) card.setName(requiredName(request.getName()));
        if (request.includes(Field.GENDER)) card.setGender(request.getGender());
        if (request.includes(Field.AGE)) card.setAge(request.getAge());
        if (request.includes(Field.ROLE_TYPE)) card.setRoleType(defaultRole(request.getRoleType()));
        if (request.includes(Field.IDENTITY)) card.setIdentity(request.getIdentity());
        if (request.includes(Field.APPEARANCE)) card.setAppearance(request.getAppearance());
        if (request.includes(Field.PERSONALITY)) card.setPersonality(request.getPersonality());
        if (request.includes(Field.BACKGROUND)) card.setBackground(request.getBackground());
        // 只在显式提交时序列化并写入 extra，清空时写入空数组。
        boolean writeExtra = request.includes(Field.EXTRA);
        List<CharacterExtraField> extra = writeExtra ? normalizeExtra(request.getExtra()) : readExtra(card);
        if (writeExtra) card.setExtra(json.writeValueAsString(extra));
        card.setUpdateAt(LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS));
        if (characters.updateByRevision(card, request.getRevision(), writeExtra) != 1) {
            throw new BizException(CharacterErrorCode.REVISION_CONFLICT);
        }
        card.setRevision(card.getRevision() + 1);
        return CharacterView.from(card, extra);
    }

    /** 以当前小说全部正常人物的目标顺序为输入，所有批次在同一事务中更新。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void sort(Long userId, Long novelId, List<Long> characterIds) {
        novels.ownedNovel(userId, novelId, true);
        Set<Long> selection = new HashSet<>(characterIds);
        if (selection.size() != characterIds.size()) throw new BizException(CommonErrorCode.PARAM_INVALID);
        Map<Long, Long> currentOrder = characters.selectActivePositions(novelId).stream()
                .collect(Collectors.toMap(SortPosition::id, SortPosition::sortOrder));
        if (!currentOrder.keySet().containsAll(selection)) throw new BizException(CommonErrorCode.NOT_FOUND);
        if (currentOrder.size() != selection.size()) throw new BizException(CommonErrorCode.PARAM_INVALID);

        List<SortPosition> changed = new ArrayList<>();
        for (int index = 0; index < characterIds.size(); index++) {
            Long id = characterIds.get(index);
            if (currentOrder.get(id) != index) changed.add(new SortPosition(id, (long) index));
        }

        LocalDateTime now = LocalDateTime.now();
        for (int start = 0; start < changed.size(); start += SORT_BATCH_SIZE) {
            List<SortPosition> batch = changed.subList(start, Math.min(start + SORT_BATCH_SIZE, changed.size()));
            if (characters.updateSortOrder(novelId, batch, now) != batch.size()) {
                throw new BizException(CommonErrorCode.INTERNAL_ERROR);
            }
        }
    }

    public void remove(Long userId, Long novelId, Long characterId) {
        trash.remove(userId, novelId, "character", characterId);
    }

    private NovelCharacter activeCharacter(Long novelId, Long id) {
        NovelCharacter card = characters.selectActive(novelId, id);
        if (card == null) throw new BizException(CommonErrorCode.NOT_FOUND);
        return card;
    }

    private CharacterView view(NovelCharacter card) {
        return CharacterView.from(card, readExtra(card));
    }

    private List<CharacterExtraField> readExtra(NovelCharacter card) {
        return card.getExtra() == null ? List.of() : json.readValue(card.getExtra(), EXTRA_FIELDS);
    }

    private List<CharacterExtraField> normalizeExtra(List<CharacterExtraField> fields) {
        if (fields == null) return List.of();
        return fields.stream().map(field -> new CharacterExtraField(field.label().strip(), field.value())).toList();
    }

    private String requiredName(String name) {
        if (name == null || name.isBlank()) throw new BizException(CommonErrorCode.PARAM_INVALID);
        return name.strip();
    }

    private int defaultRole(Integer roleType) {
        return roleType == null ? 0 : roleType;
    }
}
