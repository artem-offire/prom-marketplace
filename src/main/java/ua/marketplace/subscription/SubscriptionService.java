package ua.marketplace.subscription;

import static ua.marketplace.billing.AccountCodes.REVENUE_SUBSCRIPTION;
import static ua.marketplace.billing.AccountCodes.sellerBalance;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ua.marketplace.billing.BalanceService;
import ua.marketplace.billing.LedgerService;
import ua.marketplace.billing.Posting;
import ua.marketplace.billing.PostingLine;
import ua.marketplace.billing.TransactionType;
import ua.marketplace.common.error.BusinessRuleException;
import ua.marketplace.common.error.ErrorCode;
import ua.marketplace.common.error.NotFoundException;
import ua.marketplace.common.money.Money;
import ua.marketplace.subscription.dto.PlanChangeQuote;
import ua.marketplace.subscription.dto.PlanDto;
import ua.marketplace.subscription.dto.SubscriptionDto;

@Service
public class SubscriptionService {

    private final SubscriptionRepository subscriptionRepo;
    private final PlanRepository planRepo;
    private static final int EXPIRY_WARNING_DAYS = 3;

    private final LedgerService ledger;
    private final BalanceService balanceService;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public SubscriptionService(SubscriptionRepository subscriptionRepo, PlanRepository planRepo,
                               LedgerService ledger, BalanceService balanceService,
                               ApplicationEventPublisher events, Clock clock) {
        this.subscriptionRepo = subscriptionRepo;
        this.planRepo = planRepo;
        this.ledger = ledger;
        this.balanceService = balanceService;
        this.events = events;
        this.clock = clock;
    }

    @Transactional
    public void assignFree(Long sellerId) {
        if (subscriptionRepo.findBySellerIdAndStatus(sellerId, SubscriptionStatus.ACTIVE).isPresent()) {
            return;
        }
        subscriptionRepo.save(new Subscription(sellerId, PlanCode.FREE, BillingPeriod.MONTHLY, Money.ZERO,
            LocalDate.now(clock), null));
    }

    @Transactional(readOnly = true)
    public List<PlanDto> listPlans() {
        return planRepo.findAllByOrderByMonthlyPriceAsc().stream()
            .map(p -> new PlanDto(
                p.getCode(),
                p.getName(),
                p.getMonthlyPrice().amount(),
                p.getYearlyPrice().amount(),
                p.getProductLimit(),
                p.isMarketplaceVisible(),
                p.getFeatures().stream().sorted(Comparator.comparing(PlanFeature::name)).toList()))
            .toList();
    }

    @Transactional(readOnly = true)
    public SubscriptionDto getActive(Long sellerId) {
        return subscriptionRepo.findBySellerIdAndStatus(sellerId, SubscriptionStatus.ACTIVE)
            .map(this::toDto)
            .orElseThrow(() -> new NotFoundException(ErrorCode.SELLER_NOT_FOUND, "Seller not found: " + sellerId));
    }

    @Transactional
    public SubscriptionDto purchase(Long sellerId, PlanCode planCode, BillingPeriod period) {
        if (planCode == PlanCode.FREE) {
            throw new BusinessRuleException(ErrorCode.INVALID_PLAN_CHANGE, "FREE plan cannot be purchased");
        }
        Plan plan = planRepo.findById(planCode)
            .orElseThrow(() -> new NotFoundException(ErrorCode.PLAN_NOT_FOUND, "Plan not found: " + planCode));
        Subscription current = subscriptionRepo.findBySellerIdAndStatus(sellerId, SubscriptionStatus.ACTIVE)
            .orElseThrow(() -> new NotFoundException(ErrorCode.SELLER_NOT_FOUND, "Seller not found: " + sellerId));

        if (current.getPlanCode() != PlanCode.FREE) {
            return toDto(changePlanInternal(current, plan, period, LocalDate.now(clock)));
        }
        Subscription next = startPaid(sellerId, plan, period, plan.priceFor(period), LocalDate.now(clock));
        current.cancel();
        return toDto(next);
    }

    /** Розрахунок зміни пакета без змін у даних (для сторінки підтвердження). */
    @Transactional(readOnly = true)
    public PlanChangeQuote quoteChange(Long sellerId, PlanCode planCode, BillingPeriod period) {
        return quoteChange(sellerId, planCode, period, LocalDate.now(clock));
    }

    @Transactional(readOnly = true)
    public PlanChangeQuote quoteChange(Long sellerId, PlanCode planCode, BillingPeriod period, LocalDate today) {
        Subscription current = active(sellerId);
        Plan plan = plan(planCode);
        return quote(current, plan, period, today);
    }

    /**
     * Зміна пакета посеред періоду: підвищення з перерахунком (діє з сьогодні),
     * зниження відкладається до кінця поточного періоду без списання.
     */
    @Transactional
    public PlanChangeQuote changePlan(Long sellerId, PlanCode planCode, BillingPeriod period) {
        return changePlan(sellerId, planCode, period, LocalDate.now(clock));
    }

    @Transactional
    public PlanChangeQuote changePlan(Long sellerId, PlanCode planCode, BillingPeriod period, LocalDate today) {
        Subscription current = active(sellerId);
        Plan plan = plan(planCode);
        PlanChangeQuote quote = quote(current, plan, period, today);
        if (current.getPlanCode() == PlanCode.FREE) {
            if (planCode == PlanCode.FREE) {
                throw new BusinessRuleException(ErrorCode.INVALID_PLAN_CHANGE, "Already on FREE plan");
            }
            startPaid(sellerId, plan, period, plan.priceFor(period), today);
            current.cancel();
            subscriptionRepo.save(current);
            return quote;
        }
        changePlanInternal(current, plan, period, today);
        return quote;
    }

    /** Дата завершення платного пакета, якщо до неї лишилось 3 дні або менше. */
    @Transactional(readOnly = true)
    public Optional<LocalDate> expiryWarning(Long sellerId) {
        return expiryWarning(sellerId, LocalDate.now(clock));
    }

    @Transactional(readOnly = true)
    public Optional<LocalDate> expiryWarning(Long sellerId, LocalDate today) {
        Subscription s = active(sellerId);
        if (s.getPlanCode() == PlanCode.FREE || s.getEndDate() == null) {
            return Optional.empty();
        }
        return today.plusDays(EXPIRY_WARNING_DAYS).isBefore(s.getEndDate())
            ? Optional.empty()
            : Optional.of(s.getEndDate());
    }

    /** Завершує прострочені підписки всіх продавців. Повертає кількість оброблених. */
    @Transactional
    public int expireDue(LocalDate today) {
        int count = 0;
        for (Subscription s : subscriptionRepo.findByStatusAndEndDateBefore(SubscriptionStatus.ACTIVE, today)) {
            expire(s, today);
            count++;
        }
        return count;
    }

    /** Те саме для одного продавця (ідемпотентно). */
    @Transactional
    public int expireDue(Long sellerId, LocalDate today) {
        Subscription s = subscriptionRepo.findBySellerIdAndStatus(sellerId, SubscriptionStatus.ACTIVE).orElse(null);
        if (s == null || s.getEndDate() == null || !s.getEndDate().isBefore(today)) {
            return 0;
        }
        expire(s, today);
        return 1;
    }

    private void expire(Subscription s, LocalDate today) {
        s.expire();
        subscriptionRepo.saveAndFlush(s);
        Long sellerId = s.getSellerId();
        PlanCode pending = s.getPendingPlanCode();
        Plan next = null;
        if (pending != null && pending != PlanCode.FREE) {
            Plan candidate = plan(pending);
            BillingPeriod period = s.getPendingBillingPeriod() == null
                ? BillingPeriod.MONTHLY : s.getPendingBillingPeriod();
            Money price = candidate.priceFor(period);
            if (balanceService.balanceOf(sellerId).isGreaterThanOrEqualTo(price)) {
                startPaid(sellerId, candidate, period, price, today);
                next = candidate;
            }
        }
        if (next == null) {
            next = plan(PlanCode.FREE);
            subscriptionRepo.save(new Subscription(sellerId, PlanCode.FREE, BillingPeriod.MONTHLY, Money.ZERO,
                today, null));
        }
        events.publishEvent(new SubscriptionExpiredEvent(sellerId, next.getCode(), next.getProductLimit()));
    }

    private Subscription changePlanInternal(Subscription current, Plan plan, BillingPeriod period, LocalDate today) {
        Plan currentPlan = plan(current.getPlanCode());
        if (plan.getCode() == current.getPlanCode() && period == current.getBillingPeriod()) {
            throw new BusinessRuleException(ErrorCode.INVALID_PLAN_CHANGE, "Plan is already active");
        }
        if (!isUpgrade(currentPlan, current.getBillingPeriod(), plan, period)) {
            current.scheduleChange(plan.getCode(), period);
            subscriptionRepo.save(current);
            return current;
        }
        Money credit = PlanChangeCalculator.credit(current.getPricePaid(), current.getStartDate(),
            current.getEndDate(), today);
        Money charge = PlanChangeCalculator.charge(plan.priceFor(period), credit);
        Subscription next = startPaid(current.getSellerId(), plan, period, charge, today);
        current.cancel();
        subscriptionRepo.save(current);
        return next;
    }

    private PlanChangeQuote quote(Subscription current, Plan plan, BillingPeriod period, LocalDate today) {
        Money newPrice = plan.priceFor(period);
        if (current.getPlanCode() == PlanCode.FREE) {
            return new PlanChangeQuote(current.getPlanCode(), plan.getCode(), period, newPrice.amount(),
                Money.ZERO.amount(), newPrice.amount(), false, today);
        }
        Plan currentPlan = plan(current.getPlanCode());
        if (!isUpgrade(currentPlan, current.getBillingPeriod(), plan, period)) {
            return new PlanChangeQuote(current.getPlanCode(), plan.getCode(), period, newPrice.amount(),
                Money.ZERO.amount(), Money.ZERO.amount(), true, current.getEndDate());
        }
        Money credit = PlanChangeCalculator.credit(current.getPricePaid(), current.getStartDate(),
            current.getEndDate(), today);
        return new PlanChangeQuote(current.getPlanCode(), plan.getCode(), period, newPrice.amount(),
            credit.amount(), PlanChangeCalculator.charge(newPrice, credit).amount(), false, today);
    }

    private static boolean isUpgrade(Plan current, BillingPeriod currentPeriod, Plan next, BillingPeriod period) {
        int byPrice = next.getMonthlyPrice().compareTo(current.getMonthlyPrice());
        if (byPrice != 0) {
            return byPrice > 0;
        }
        return currentPeriod == BillingPeriod.MONTHLY && period == BillingPeriod.YEARLY;
    }

    private Subscription startPaid(Long sellerId, Plan plan, BillingPeriod period, Money charge, LocalDate start) {
        LocalDate end = period == BillingPeriod.MONTHLY ? start.plusMonths(1) : start.plusYears(1);
        Subscription next = subscriptionRepo.save(
            new Subscription(sellerId, plan.getCode(), period, plan.priceFor(period), start, end));
        if (charge.isPositive()) {
            ledger.post(new Posting(
                TransactionType.SUBSCRIPTION_CHARGE,
                "SUB:" + next.getId(),
                "SUBSCRIPTION",
                String.valueOf(next.getId()),
                "Оплата пакета " + plan.getCode(),
                false,
                List.of(
                    PostingLine.debit(sellerBalance(sellerId), charge),
                    PostingLine.credit(REVENUE_SUBSCRIPTION, charge))));
        }
        return next;
    }

    private Subscription active(Long sellerId) {
        return subscriptionRepo.findBySellerIdAndStatus(sellerId, SubscriptionStatus.ACTIVE)
            .orElseThrow(() -> new NotFoundException(ErrorCode.SELLER_NOT_FOUND, "Seller not found: " + sellerId));
    }

    private Plan plan(PlanCode code) {
        return planRepo.findById(code)
            .orElseThrow(() -> new NotFoundException(ErrorCode.PLAN_NOT_FOUND, "Plan not found: " + code));
    }

    private SubscriptionDto toDto(Subscription s) {
        return new SubscriptionDto(s.getId(), s.getSellerId(), s.getPlanCode(), s.getBillingPeriod(),
            s.getPricePaid().amount(), s.getStartDate(), s.getEndDate(), s.getStatus(), s.getPendingPlanCode());
    }
}
