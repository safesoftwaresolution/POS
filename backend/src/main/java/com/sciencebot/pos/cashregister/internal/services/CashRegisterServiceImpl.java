package com.sciencebot.pos.cashregister.internal.services;

import com.sciencebot.pos.cashregister.CashMovementCommand;
import com.sciencebot.pos.cashregister.CashMovementDto;
import com.sciencebot.pos.cashregister.CashMovementType;
import com.sciencebot.pos.finance.FinanceFacade;
import com.sciencebot.pos.cashregister.CashSessionRequiredException;
import com.sciencebot.pos.cashregister.CashSessionClosedException;
import com.sciencebot.pos.cashregister.internal.entities.CashMovement;
import com.sciencebot.pos.cashregister.internal.repositories.CashMovementRepository;
import com.sciencebot.pos.audit.AuditAction;
import com.sciencebot.pos.audit.AuditFacade;
import com.sciencebot.pos.audit.FieldChange;
import com.sciencebot.pos.cashregister.*;
import com.sciencebot.pos.cashregister.internal.entities.CashRegisterSettings;
import com.sciencebot.pos.cashregister.internal.entities.CashSession;
import com.sciencebot.pos.cashregister.internal.entities.CashSessionTotal;
import com.sciencebot.pos.cashregister.internal.mappers.CashSessionMapper;
import com.sciencebot.pos.cashregister.internal.repositories.CashRegisterReadDao;
import com.sciencebot.pos.cashregister.internal.repositories.CashRegisterReadDao.LiveTotals;
import com.sciencebot.pos.cashregister.internal.repositories.CashRegisterReadDao.SessionRow;
import com.sciencebot.pos.cashregister.internal.repositories.CashRegisterSettingsRepository;
import com.sciencebot.pos.cashregister.internal.repositories.CashSessionRepository;
import com.sciencebot.pos.cashregister.internal.repositories.CashSessionTotalRepository;
import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.stores.StoreFacade;
import com.sciencebot.pos.users.UserFacade;
import jakarta.persistence.EntityNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;

@Service
@Transactional(readOnly = true)
public class CashRegisterServiceImpl implements CashRegisterFacade {

    private static final Logger log = LoggerFactory.getLogger(CashRegisterServiceImpl.class);
    private static final String AUDIT_ENTITY = "CASH_SESSION";
    /** A summary lists its sessions, so it is capped; a longer range should be asked in pieces. */
    private static final int SUMMARY_MAX_SESSIONS = 5000;

    private final CashSessionRepository sessions;
    private final CashSessionTotalRepository totalsRepository;
    private final CashRegisterSettingsRepository settings;
    private final CashRegisterReadDao readDao;
    private final CashSessionMapper mapper;
    private final UserFacade userFacade;
    private final AuditFacade auditFacade;
    private final StoreFacade stores;
    private final Duration maxOpen;
    private final CashMovementRepository movementRepository;
    private final FinanceFacade finance;

    public CashRegisterServiceImpl(CashSessionRepository sessions, CashSessionTotalRepository totalsRepository,
                                   CashRegisterSettingsRepository settings, CashRegisterReadDao readDao,
                                   CashSessionMapper mapper, @Lazy UserFacade userFacade, AuditFacade auditFacade,
                                   @Lazy StoreFacade stores,
                                   @Value("${cash-register.max-open-hours:24}") long maxOpenHours,
                                   CashMovementRepository movementRepository, @Lazy FinanceFacade finance) {
        this.movementRepository = movementRepository;
        this.finance = finance;
        this.sessions = sessions;
        this.totalsRepository = totalsRepository;
        this.settings = settings;
        this.readDao = readDao;
        this.mapper = mapper;
        this.userFacade = userFacade;
        this.auditFacade = auditFacade;
        this.stores = stores;
        this.maxOpen = Duration.ofHours(maxOpenHours);
    }

    private record Actor(Long userId, String username, boolean seller) {
    }

    private Actor actor() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || auth.getName() == null) {
            throw new IllegalStateException("No se pudo identificar al usuario autenticado");
        }
        Long userId = userFacade.findByUsername(auth.getName()).map(u -> u.id())
                .orElseThrow(() -> new IllegalStateException("No se pudo identificar al usuario autenticado"));
        boolean seller = auth.getAuthorities().stream().anyMatch(a -> "ROLE_SELLER".equals(a.getAuthority()));
        return new Actor(userId, auth.getName(), seller);
    }

    @Override
    @Transactional
    public CashSessionDto open(OpenCashSessionCommand command) {
        if (command == null || command.openingFloat() == null) {
            throw new IllegalArgumentException("El fondo inicial es obligatorio (puede ser 0)");
        }
        if (command.openingFloat().signum() < 0) {
            throw new IllegalArgumentException("El fondo inicial no puede ser negativo");
        }
        Long storeId = requireStoreId();
        Actor actor = actor();
        Optional<CashSession> existing = sessions.findByStoreIdAndOpenUserId(storeId, actor.userId());
        if (existing.isPresent()) {
            boolean stale = existing.get().getOpenedAt().plus(maxOpen).isBefore(LocalDateTime.now());
            throw new IllegalStateException(stale
                    ? "Tu caja " + existing.get().getId() + " lleva abierta demasiado tiempo: ciérrala antes de abrir otra."
                    : "Ya tienes una caja abierta (" + existing.get().getId() + ").");
        }

        LocalDateTime now = LocalDateTime.now();
        CashSession session = new CashSession();
        session.setStoreId(storeId);
        session.setUserId(actor.userId());
        session.setOpenUserId(actor.userId());
        session.setStatus(CashSessionStatus.OPEN);
        session.setOpeningFloat(command.openingFloat().setScale(2, RoundingMode.HALF_UP));
        session.setOpenedAt(now);
        session.setLastActivityAt(now);
        try {
            // The UNIQUE on open_user_id decides a double click or two tabs: the loser gets a 409, not a 500.
            session = sessions.saveAndFlush(session);
        } catch (DataIntegrityViolationException e) {
            throw new IllegalStateException("Ya tienes una caja abierta.");
        }
        return toDto(session.getId(), storeId);
    }

    @Override
    public Optional<CashSessionDto> current() {
        Long storeId = requireStoreId();
        Actor actor = actor();
        return sessions.findByStoreIdAndOpenUserId(storeId, actor.userId()).map(s -> toDto(s.getId(), storeId));
    }

    @Override
    @Transactional
    public CashSessionDto close(Long sessionId, CloseCashSessionCommand command) {
        Long storeId = requireStoreId();
        CashSession session = require(sessionId, storeId);
        Actor actor = actor();
        if (!session.getUserId().equals(actor.userId())) {
            throw new AccessDeniedException("Solo quien abrió la caja puede cerrarla; el administrador puede forzar el cierre.");
        }
        return closeInternal(session, actor, command, false);
    }

    @Override
    @Transactional
    public CashSessionDto forceClose(Long sessionId, CloseCashSessionCommand command) {
        Long storeId = requireStoreId();
        CashSession session = require(sessionId, storeId);
        return closeInternal(session, actor(), command, true);
    }

    private CashSessionDto closeInternal(CashSession session, Actor actor, CloseCashSessionCommand command, boolean forced) {
        if (command == null || command.countedCash() == null) {
            throw new IllegalArgumentException("El efectivo contado es obligatorio");
        }
        if (command.countedCash().signum() < 0) {
            throw new IllegalArgumentException("El efectivo contado no puede ser negativo");
        }
        String note = clean(command.note());
        if (forced && note == null) {
            throw new IllegalArgumentException("Un cierre forzado necesita una nota que explique por qué");
        }
        Long storeId = session.getStoreId();
        Long id = session.getId();
        if (session.getStatus() == CashSessionStatus.CLOSED) {
            return toDto(id, storeId); // closing twice is harmless: the first close wins
        }

        // Flips OPEN to CLOSED atomically. It waits for any sale still touching this session (their row lock), and any
        // sale arriving later finds it closed, so the totals read below are complete and final.
        if (sessions.closeIfOpen(id, storeId, LocalDateTime.now(), actor.userId(), CashSessionStatus.OPEN, CashSessionStatus.CLOSED) == 0) {
            return toDto(id, storeId);
        }
        LiveTotals live = readDao.liveTotals(List.of(id)).getOrDefault(id, LiveTotals.empty());
        BigDecimal expected = live.expectedCash(session.getOpeningFloat()).setScale(2, RoundingMode.HALF_UP);
        BigDecimal counted = command.countedCash().setScale(2, RoundingMode.HALF_UP);
        BigDecimal difference = counted.subtract(expected);
        if (difference.signum() != 0 && note == null) {
            // Throwing rolls the whole transaction back, so the session is still open for another attempt.
            throw new IllegalArgumentException("Hay una diferencia de " + difference.toPlainString()
                    + " entre lo contado y lo esperado (" + expected.toPlainString() + "): escribe una nota que la explique");
        }
        sessions.freeze(id, storeId, expected, counted, difference, note);
        List<CashSessionTotal> rows = new ArrayList<>();
        live.byMethod().forEach((method, amount) -> {
            CashSessionTotal total = new CashSessionTotal();
            total.setId(new CashSessionTotal.Key(id, method));
            total.setAmount(amount);
            rows.add(total);
        });
        totalsRepository.saveAllAndFlush(rows);

        if (difference.signum() != 0 || forced) {
            Map<String, FieldChange> changes = new LinkedHashMap<>();
            changes.put("expectedCash", new FieldChange(expected, counted));
            if (forced) {
                changes.put("forcedCloseBy", new FieldChange(session.getUserId(), actor.userId()));
            }
            auditFacade.record(AUDIT_ENTITY, id, AuditAction.UPDATE, actor.userId(), actor.username(), changes);
        }
        return toDto(id, storeId);
    }

    @Override
    @Transactional
    public CashSessionDto addMovement(CashMovementCommand command) {
        if (command == null || command.type() == null) {
            throw new IllegalArgumentException("Indica si es una entrada o una salida de efectivo");
        }
        if (command.amount() == null || command.amount().setScale(2, RoundingMode.HALF_UP).signum() <= 0) {
            throw new IllegalArgumentException("El valor debe ser mayor que cero");
        }
        String reason = clean(command.reason());
        if (reason == null || reason.length() > 200) {
            throw new IllegalArgumentException("Escribe el motivo (hasta 200 caracteres)");
        }
        String category = clean(command.category());
        if (category != null && category.length() > 60) {
            throw new IllegalArgumentException("La categoría puede tener hasta 60 caracteres");
        }
        Long storeId = requireStoreId();
        Actor actor = actor();
        CashSession session = sessions.findByStoreIdAndOpenUserId(storeId, actor.userId())
                .orElseThrow(CashSessionRequiredException::new);
        Long id = session.getId();
        LocalDateTime now = LocalDateTime.now();
        // Same row lock a sale takes: a close waits for this movement, and two withdrawals are checked one at a time.
        if (sessions.touchIfOpen(id, storeId, now, CashSessionStatus.OPEN) == 0) {
            throw new CashSessionClosedException();
        }
        BigDecimal amount = command.amount().setScale(2, RoundingMode.HALF_UP);
        if (command.type() == CashMovementType.OUT) {
            BigDecimal inDrawer = readDao.liveTotals(List.of(id)).getOrDefault(id, LiveTotals.empty())
                    .expectedCash(session.getOpeningFloat());
            if (amount.compareTo(inDrawer) > 0) {
                throw new IllegalArgumentException("En la caja solo hay " + inDrawer.stripTrailingZeros().toPlainString()
                        + ": no puedes sacar más que eso");
            }
        }
        CashMovement movement = new CashMovement();
        movement.setStoreId(storeId);
        movement.setSessionId(id);
        movement.setUserId(actor.userId());
        movement.setType(command.type());
        movement.setAmount(amount);
        movement.setReason(reason);
        movement.setCreatedAt(now);
        movementRepository.saveAndFlush(movement);
        if (command.type() == CashMovementType.OUT) {
            // Same transaction: a withdrawal and its expense in finance are saved together or not at all.
            finance.recordCashWithdrawal(movement.getId(), amount, category, reason);
        }
        return toDto(id, storeId);
    }

    @Override
    public List<CashMovementDto> movements(Long sessionId) {
        getById(sessionId); // same visibility: a seller only sees their own
        return movementRepository.findBySessionIdAndStoreIdOrderByIdDesc(sessionId, requireStoreId()).stream()
                .map(mapper::toDto)
                .toList();
    }

    @Override
    public CashClosingReportDto closingReport(Long sessionId) {
        CashSessionDto session = getById(sessionId); // same visibility: a seller only sees their own
        Long storeId = requireStoreId();
        LiveTotals live = readDao.liveTotals(List.of(sessionId)).get(sessionId);
        List<CashMovementDto> chronological = new ArrayList<>(
                movementRepository.findBySessionIdAndStoreIdOrderByIdDesc(sessionId, storeId).stream().map(mapper::toDto).toList());
        Collections.reverse(chronological);
        return mapper.toClosingReport(session, live, readDao.salesCountByMethod(sessionId), chronological);
    }

    @Override
    public CashSessionDto getById(Long sessionId) {
        Long storeId = requireStoreId();
        Actor actor = actor();
        SessionRow row = readDao.findRow(sessionId, storeId)
                .filter(r -> !actor.seller() || r.userId().equals(actor.userId()))
                .orElseThrow(() -> new EntityNotFoundException("Caja no encontrada con ID: " + sessionId));
        return toDtos(List.of(row)).get(0);
    }

    @Override
    public Page<CashSessionDto> list(LocalDateTime from, LocalDateTime to, Long userId, CashSessionStatus status, Pageable pageable) {
        Long storeId = requireStoreId();
        Actor actor = actor();
        Long effectiveUser = actor.seller() ? actor.userId() : userId;
        List<SessionRow> rows = readDao.findRows(storeId, effectiveUser, status, from, to, pageable.getPageSize(), pageable.getOffset());
        long total = readDao.count(storeId, effectiveUser, status, from, to);
        return new PageImpl<>(toDtos(rows), pageable, total);
    }

    @Override
    public CashSummaryDto summary(LocalDateTime from, LocalDateTime to) {
        Long storeId = requireStoreId();
        List<CashSessionDto> dtos = toDtos(readDao.findRows(storeId, null, null, from, to, SUMMARY_MAX_SESSIONS, 0));
        Map<String, BigDecimal> byMethod = new LinkedHashMap<>();
        BigDecimal expected = BigDecimal.ZERO;
        BigDecimal counted = BigDecimal.ZERO;
        BigDecimal net = BigDecimal.ZERO;
        long open = 0;
        for (CashSessionDto dto : dtos) {
            dto.totalByPaymentMethod().forEach((method, amount) -> byMethod.merge(method, amount, BigDecimal::add));
            expected = expected.add(dto.expectedCash());
            if (dto.status() == CashSessionStatus.OPEN) {
                open++;
            } else {
                counted = counted.add(dto.countedCash());
                net = net.add(dto.difference());
            }
        }
        return new CashSummaryDto(from, to, byMethod, expected, counted, net, open, dtos);
    }

    @Override
    @Transactional
    public Optional<Long> attachToOpenSession(Long userId) {
        Long storeId = requireStoreId();
        Optional<CashSession> open = userId == null ? Optional.empty() : sessions.findByStoreIdAndOpenUserId(storeId, userId);
        if (open.isPresent()) {
            Long id = open.get().getId();
            if (sessions.touchIfOpen(id, storeId, LocalDateTime.now(), CashSessionStatus.OPEN) == 0) {
                throw new CashSessionClosedException();
            }
            return Optional.of(id);
        }
        if (isRequired(storeId)) {
            throw new CashSessionRequiredException();
        }
        return Optional.empty();
    }

    @Override
    @Transactional
    public boolean lockIfOpen(Long sessionId) {
        return sessions.touchIfOpen(sessionId, requireStoreId(), LocalDateTime.now(), CashSessionStatus.OPEN) > 0;
    }

    @Override
    public CashRegisterAccessDto getAccess(Long storeId) {
        stores.getById(storeId);
        return new CashRegisterAccessDto(isRequired(storeId));
    }

    @Override
    @Transactional
    public CashRegisterAccessDto setRequired(Long storeId, boolean required) {
        stores.getById(storeId);
        CashRegisterSettings row = settings.findById(storeId).orElseGet(CashRegisterSettings::new);
        row.setStoreId(storeId);
        row.setRequired(required);
        row.setUpdatedAt(LocalDateTime.now());
        settings.save(row);
        log.info("Cash session {} for store {}", required ? "required" : "optional", storeId);
        return new CashRegisterAccessDto(required);
    }

    private boolean isRequired(Long storeId) {
        return settings.findById(storeId).map(CashRegisterSettings::isRequired).orElse(false);
    }

    private CashSession require(Long id, Long storeId) {
        return sessions.findByIdAndStoreId(id, storeId)
                .orElseThrow(() -> new EntityNotFoundException("Caja no encontrada con ID: " + id));
    }

    private CashSessionDto toDto(Long id, Long storeId) {
        SessionRow row = readDao.findRow(id, storeId)
                .orElseThrow(() -> new EntityNotFoundException("Caja no encontrada con ID: " + id));
        return toDtos(List.of(row)).get(0);
    }

    private List<CashSessionDto> toDtos(List<SessionRow> rows) {
        List<Long> all = rows.stream().map(SessionRow::id).toList();
        List<Long> closed = rows.stream().filter(r -> r.status() == CashSessionStatus.CLOSED).map(SessionRow::id).toList();
        Map<Long, LiveTotals> live = readDao.liveTotals(all);
        Map<Long, Map<String, BigDecimal>> frozen = readDao.frozenTotals(closed);
        LocalDateTime now = LocalDateTime.now();
        return rows.stream().map(r -> mapper.toDto(r, live.get(r.id()), frozen.get(r.id()), maxOpen, now)).toList();
    }

    private static String clean(String note) {
        return (note == null || note.isBlank()) ? null : note.trim();
    }

    private static Long requireStoreId() {
        Long storeId = TenantContext.getStoreId();
        if (storeId == null) {
            throw new IllegalStateException("No hay un local activo en el contexto de la solicitud");
        }
        return storeId;
    }
}
