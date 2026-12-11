import { get, post } from './http'
import type { DockInfo } from './types'

export const docksApi = {
  verify(dockNo: string) {
    return get<DockInfo>(`/api/v1/docks/${encodeURIComponent(dockNo)}`)
  },
}
