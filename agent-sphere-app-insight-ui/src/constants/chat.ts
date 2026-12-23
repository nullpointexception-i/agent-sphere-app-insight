export const CHAT_SCENE_STORAGE_KEY = 'insight.chatSceneId';

export const INSIGHT_APP_KEY = 'insight';

export function sceneTrainingRoute(appKey: string, sceneId: string | number) {
  return `/apps/${appKey}/scenes/${sceneId}/training`;
}
