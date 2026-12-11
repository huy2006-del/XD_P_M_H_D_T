
import { useCallback, useEffect, useState } from "react";
import { Link, useParams, useLocation } from "react-router-dom";
import axios from "axios";
import { ArrowLeft, RefreshCw } from "lucide-react";

import MachineSlotGrid from "../components/MachineSlotGrid";
import SlotConfigModal from "../components/SlotConfigModal";
import { getMachineSlots } from "../services/slotService";
import type { MachineSlot } from "../slotTypes";

import "../slots.css";

export default function MachineSlotsPage() {
  const { machineId } = useParams<{ machineId: string }>();
  const location = useLocation();
  const isOperator = location.pathname.startsWith("/operator");
  const backUrl = isOperator ? "/operator/machines" : "/admin/machines";

  const [slots, setSlots] = useState<MachineSlot[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [selectedSlot, setSelectedSlot] = useState<MachineSlot | null>(null);

  const loadSlots = useCallback(async () => {
    const id = Number(machineId);

    if (!Number.isSafeInteger(id) || id <= 0) {
      setError("Mã máy không hợp lệ.");
      setLoading(false);
      return;
    }

    setLoading(true);
    setError("");

    try {
      const data = await getMachineSlots(id);
      setSlots(data);
    } catch (err: unknown) {
      const message = axios.isAxiosError(err)
        ? err.response?.data?.message ??
          "Không thể tải danh sách khay từ Backend."
        : "Đã xảy ra lỗi không xác định.";

      setError(String(message));
      throw err;
    } finally {
      setLoading(false);
    }
  }, [machineId]);

  useEffect(() => {
    void loadSlots().catch(() => {});
  }, [loadSlots]);

  const totalSlots = slots.length;
  const totalStock = slots.reduce((sum, item) => sum + item.currentStock, 0);
  const totalCapacity = slots.reduce((sum, item) => sum + item.capacity, 0);

  return (
    <div className="fv-slots-page">
      <div className="fv-slots-heading">
        <div>
          <div className="fv-slots-title-row">
            <h1>Quản lý khay hàng</h1>
            {machineId && (
              <span className="fv-machine-badge">Máy #{machineId}</span>
            )}
          </div>
          <p className="fv-slots-subtitle">
            {!loading && !error && totalSlots > 0
              ? `${totalSlots} khay • Tồn kho ${totalStock}/${totalCapacity} sản phẩm`
              : "Theo dõi tồn kho và cấu hình sản phẩm cho từng khay."}
          </p>
        </div>

        <div className="fv-slots-actions">
          <Link to={backUrl} className="fv-slot-back">
            <ArrowLeft size={16} />
            <span>Quay lại danh sách máy</span>
          </Link>

          <button
            type="button"
            className="fv-slot-refresh"
            onClick={() => void loadSlots().catch(() => {})}
            disabled={loading}
          >
            <RefreshCw size={15} className={loading ? "fv-spin" : ""} />
            <span>Làm mới</span>
          </button>
        </div>
      </div>

      {loading ? (
        <div className="fv-slot-empty">Đang tải danh sách khay...</div>
      ) : error ? (
        <p role="alert" className="fv-slot-error">
          {error}
        </p>
      ) : (
        <MachineSlotGrid
          slots={slots}
          onConfigure={setSelectedSlot}
        />
      )}

      {selectedSlot && (
        <SlotConfigModal
          key={selectedSlot.slotId}
          slot={selectedSlot}
          onClose={() => setSelectedSlot(null)}
          onSaved={loadSlots}
        />
      )}
    </div>
  );
}
