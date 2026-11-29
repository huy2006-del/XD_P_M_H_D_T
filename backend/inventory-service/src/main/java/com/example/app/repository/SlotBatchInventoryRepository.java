package com.example.app.repository;

import com.example.app.entity.SlotBatchInventory;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface SlotBatchInventoryRepository extends JpaRepository<SlotBatchInventory, Long> {
    // Locks an empty slot as well as one with inventory rows.
    @Query(value = "select 1 from pg_advisory_xact_lock(:slotId)", nativeQuery = true)
    int lockSlot(@Param("slotId") Long slotId);


    /** Task 2.1: các lô trong khay, hạn dùng gần nhất lên đầu. */
    List<SlotBatchInventory> findBySlotIdAndQuantityGreaterThanOrderByBatchExpiryDateAsc(Long slotId, int minQty);

    @EntityGraph(attributePaths = "batch")
    List<SlotBatchInventory> findBySlotIdInAndQuantityGreaterThanOrderByBatchExpiryDateAscIdAsc(
            List<Long> slotIds, int minQty);

    /**
     * Hàng đợi FIFO dùng khi trừ kho: khóa dòng (chống 2 giao dịch trừ trùng), chỉ lấy lô còn hạn và còn hàng.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from SlotBatchInventory s join fetch s.batch b "
            + "where s.slotId = :slotId and s.quantity > 0 and b.expiryDate >= :today "
            + "order by b.expiryDate asc, s.id asc")
    List<SlotBatchInventory> lockSellableQueue(@Param("slotId") Long slotId, @Param("today") LocalDate today);

    Optional<SlotBatchInventory> findBySlotIdAndBatchId(Long slotId, Long batchId);

    @Query("select coalesce(sum(s.quantity), 0) from SlotBatchInventory s "
            + "where s.slotId = :slotId and s.batch.expiryDate >= :today")
    long sumSellableQuantity(@Param("slotId") Long slotId, @Param("today") LocalDate today);

    @Query(value = """
            SELECT COALESCE(SUM(i.quantity), 0)
            FROM order_items i JOIN orders o ON o.id = i.order_id
            WHERE i.slot_number = :slotId AND i.dispense_result IS NULL
              AND o.payment_status = 'SUCCESS'
              AND (o.dispense_status IN ('PENDING', 'DISPENSING')
                   OR (o.dispense_status = 'JAMMED' AND EXISTS (
                       SELECT 1 FROM order_items resolved
                       WHERE resolved.order_id = o.id AND resolved.dispense_result = 'JAMMED'
                   )))
            """, nativeQuery = true)
    long sumReservedQuantityBySlotId(@Param("slotId") Long slotId);

    boolean existsBySlotIdAndQuantityGreaterThan(Long slotId, int quantity);

    @Query("select coalesce(sum(s.quantity), 0) from SlotBatchInventory s where s.slotId = :slotId")
    long sumQuantityBySlotId(@Param("slotId") Long slotId);

    @Query("select coalesce(sum(s.quantity), 0) from SlotBatchInventory s where s.batch.id = :batchId")
    long sumQuantityByBatchId(@Param("batchId") Long batchId);

    @Query("select count(distinct s.slotId) from SlotBatchInventory s where s.slotId in :slotIds and s.quantity > 0")
    long countFilledSlots(@Param("slotIds") List<Long> slotIds);
}
