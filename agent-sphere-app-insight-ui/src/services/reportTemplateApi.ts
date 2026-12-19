import { insightApiBase } from '@/shell/runtimeConfig';
import { api } from './apiClient';

export interface ReportTemplateItem {
  id: number;
  templateKey?: string | null;
  name: string;
  perspective?: string | null;
  scope: string;
  sections: string[];
  sectionTitles?: Record<string, string> | null;
  displayParams?: Record<string, unknown> | null;
  status: string;
  version: number;
  remark?: string | null;
  createdAt?: string;
  createdBy?: number | null;
  createdByName?: string | null;
}

export interface ReportTemplateDiff {
  templateId: number;
  templateKey?: string | null;
  currentVersion: number;
  proposedVersion: number;
  currentName: string;
  proposedName: string;
  addedSections: string[];
  removedSections: string[];
  orderChanged: boolean;
  changedTitles: Record<string, string>;
  changedDisplayParams: Record<string, unknown>;
}

export function getReportTemplates(token: string, perspective?: string) {
  return api<ReportTemplateItem[]>(`${insightApiBase()}/report-templates`, {
    method: 'GET',
    params: perspective ? { perspective } : undefined,
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export interface ReportTemplateInput {
  name: string;
  perspective?: string;
  scope?: string;
  sections: string[];
  sectionTitles?: Record<string, string>;
  displayParams?: Record<string, unknown>;
  remark?: string;
  expectedVersion?: number;
}

export function createReportTemplate(token: string, body: ReportTemplateInput) {
  return api<ReportTemplateItem>(`${insightApiBase()}/report-templates`, {
    method: 'POST',
    data: body,
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function previewReportTemplateUpdate(
  token: string,
  id: number,
  body: ReportTemplateInput,
) {
  return api<ReportTemplateDiff>(
    `${insightApiBase()}/report-templates/${id}/preview-update`,
    {
      method: 'POST',
      data: body,
      headers: { Authorization: `Bearer ${token}` },
      skipErrorHandler: true,
    },
  );
}

export function updateReportTemplate(
  token: string,
  id: number,
  body: ReportTemplateInput,
) {
  return api<ReportTemplateItem>(`${insightApiBase()}/report-templates/${id}`, {
    method: 'PUT',
    data: body,
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function saveReportTemplateAs(
  token: string,
  id: number,
  body: ReportTemplateInput,
) {
  return api<ReportTemplateItem>(
    `${insightApiBase()}/report-templates/${id}/save-as`,
    {
      method: 'POST',
      data: body,
      headers: { Authorization: `Bearer ${token}` },
      skipErrorHandler: true,
    },
  );
}

export function getReportTemplateVersions(token: string, id: number) {
  return api<ReportTemplateItem[]>(
    `${insightApiBase()}/report-templates/${id}/versions`,
    {
      method: 'GET',
      headers: { Authorization: `Bearer ${token}` },
      skipErrorHandler: true,
    },
  );
}

export function publishReportTemplate(token: string, id: number) {
  return api<ReportTemplateItem>(
    `${insightApiBase()}/report-templates/${id}/publish`,
    {
      method: 'POST',
      headers: { Authorization: `Bearer ${token}` },
      skipErrorHandler: true,
    },
  );
}
