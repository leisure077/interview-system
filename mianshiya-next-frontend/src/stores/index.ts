import { configureStore } from "@reduxjs/toolkit";
import loginUser from "@/stores/loginUser";
import aiHost from "@/stores/aiHost";

const store = configureStore({
  reducer: {
    loginUser,
    aiHost,
  },
});

export type RootState = ReturnType<typeof store.getState>;
export type AppDispatch = typeof store.dispatch;

export default store;
