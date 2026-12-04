import axios, { AxiosError } from "axios";
import { useAuthStore } from "../../features/auth/authStore";
import { toast } from "sonner";

interface ErrorResponseData {
  message?: string;
}

const BASE_URL =
  import.meta.env.VITE_API_URL ||
  import.meta.env.VITE_API_BASE_URL ||
  (import.meta.env.DEV ? "http://localhost:8080" : window.location.origin);
export const API_BASE_URL = BASE_URL;

export const axiosInstance = axios.create({
  baseURL: BASE_URL,
  timeout: 15_000,
  headers: {
    "Content-Type": "application/json",
  },
});

export const publicAxios = axios.create({
  baseURL: BASE_URL,
  timeout: 15_000,
  headers: {
    "Content-Type": "application/json",
  },
});

axiosInstance.interceptors.request.use(
  (config) => {
    const token = useAuthStore.getState().token;

    if (token) {
      config.headers.set("Authorization", `Bearer ${token}`);
    }

    return config;
  },
  (error) => Promise.reject(error)
);

axiosInstance.interceptors.response.use(
  (response) => response,
  (error: AxiosError<ErrorResponseData>) => {
    if (error.response?.status === 401) {
      useAuthStore.getState().logout();

      if (window.location.pathname !== "/login") {
        toast.error("Phiên đăng nhập hết hạn, vui lòng đăng nhập lại.");
        window.location.replace("/login");
      }

      return Promise.reject(error);
    }

    const errorMessage =
      error.response?.data?.message ||
      error.message ||
      "Lỗi kết nối đến máy chủ. Vui lòng thử lại!";

    if (!window.location.pathname.includes('/kiosk')) {
      toast.error(errorMessage);
    }

    return Promise.reject(error);
  }
);

export default axiosInstance;
