import { fetchApi } from '../http';

export async function getActivityDayApi(date) {
  return await fetchApi(`/backoffice/activity?date=${date}`);
}

export async function getUserActivityApi(storeId, userId, date) {
  return await fetchApi(`/backoffice/activity/stores/${storeId}/users/${userId}?date=${date}`);
}
