import { CheckCircle2, RefreshCw } from 'lucide-react';
import type { OrderResponse, PaymentAccountDTO } from '../types/kiosk';

interface VietQRPendingPanelProps {
  order: OrderResponse;
  paymentAccount: PaymentAccountDTO | null;
  timeLeft: number;
  isConfirmingPayment: boolean;
  paymentWebhookSent: boolean;
  onConfirmPayment: () => void;
  onCancel: () => void;
}

export function VietQRPendingPanel({
  order,
  paymentAccount,
  timeLeft,
  isConfirmingPayment,
  paymentWebhookSent,
  onConfirmPayment,
  onCancel,
}: VietQRPendingPanelProps) {
  const minutes = Math.floor(timeLeft / 60);
  const seconds = (timeLeft % 60).toString().padStart(2, '0');

  return (
    <>
      <div className="absolute top-0 left-0 right-0 h-3 bg-emerald-500" />
      <h2 className="text-3xl font-black text-gray-800 mb-2">Thanh Toán VietQR</h2>
      <p className="text-gray-500 font-medium mb-4 text-lg">
        Mã đơn: <span className="font-bold text-gray-800">{order.orderCode}</span>
      </p>

      {paymentAccount && (
        <div className="mb-5 inline-flex items-center gap-2 px-4 py-2 rounded-xl bg-emerald-50 border border-emerald-200 text-emerald-800 text-sm font-semibold">
          <span>{paymentAccount.bankId}</span>
          <span>•</span>
          <span className="font-mono">{paymentAccount.accountNo}</span>
          <span>•</span>
          <span>{paymentAccount.accountName}</span>
        </div>
      )}

      <div className="bg-white p-4 rounded-3xl inline-block mb-6 border-2 border-dashed border-emerald-200 shadow-sm">
        {order.qrCodeUrl ? (
          <img src={order.qrCodeUrl} className="w-64 h-64 object-contain rounded-2xl" alt="VietQR" />
        ) : (
          <div className="w-64 h-64 flex items-center justify-center text-red-500 font-semibold text-sm px-4">
            Chưa tạo được mã VietQR cho đơn hàng này.
          </div>
        )}
      </div>

      <p className="text-5xl font-black text-emerald-600 mb-6">{order.totalAmount.toLocaleString('vi-VN')} đ</p>

      <div className="flex items-center justify-center gap-3 text-orange-500 font-bold mb-6 bg-orange-50 py-3 rounded-xl text-lg">
        <RefreshCw className="w-6 h-6 animate-spin" />
        Chờ thanh toán ({minutes}:{seconds})
      </div>

      <div className="space-y-3">
        <button
          type="button"
          onClick={onConfirmPayment}
          disabled={isConfirmingPayment || paymentWebhookSent}
          className="w-full py-4 bg-emerald-600 hover:bg-emerald-700 disabled:bg-emerald-300 text-white font-black text-lg rounded-2xl shadow-lg flex items-center justify-center gap-2 transition-all active:scale-[0.99]"
        >
          {isConfirmingPayment ? (
            <>
              <RefreshCw className="w-5 h-5 animate-spin" />
              Đang xác nhận thanh toán...
            </>
          ) : paymentWebhookSent ? (
            <>
              <CheckCircle2 className="w-5 h-5" />
              Đã gửi xác nhận — Đang xử lý...
            </>
          ) : (
            <>
              <CheckCircle2 className="w-5 h-5" />
              Xác nhận Đã Thanh Toán
            </>
          )}
        </button>

        <button
          type="button"
          onClick={onCancel}
          disabled={isConfirmingPayment}
          className="w-full py-3.5 bg-gray-100 text-gray-600 font-bold text-lg rounded-2xl hover:bg-gray-200 disabled:opacity-50 transition-colors"
        >
          Hủy giao dịch
        </button>
      </div>
    </>
  );
}
