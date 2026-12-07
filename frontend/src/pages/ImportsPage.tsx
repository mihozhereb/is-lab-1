import { useEffect, useState, type FormEvent } from 'react';
import { Alert, Button, Card, Form, Spinner, Table } from 'react-bootstrap';
import { ApiError } from '../api/client';
import { importApi } from '../api/endpoints';
import type { ImportOperation, Page } from '../api/types';
import { useNotify } from '../ui/Notifications';
import { Paginator } from '../ui/Paginator';

export function ImportsPage() {
  const notify = useNotify();
  const [page, setPage] = useState(1);
  const [size, setSize] = useState(10);
  const [refresh, setRefresh] = useState(0);
  const [data, setData] = useState<Page<ImportOperation> | null>(null);
  const [historyLoading, setHistoryLoading] = useState(true);
  const [uploading, setUploading] = useState(false);
  const [error, setError] = useState<Error | null>(null);

  useEffect(() => {
    let active = true;
    setHistoryLoading(true);
    importApi.history(page, size)
      .then((result) => {
        if (active) setData(result);
      })
      .catch((failure: Error) => {
        if (active) notify.error(failure.message);
      })
      .finally(() => {
        if (active) setHistoryLoading(false);
      });
    return () => { active = false; };
  }, [page, size, refresh, notify]);

  const upload = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    const form = event.currentTarget;
    const file = new FormData(form).get('file');
    if (!(file instanceof File) || uploading) return;

    setError(null);
    setUploading(true);
    try {
      const operation = await importApi.upload(file);
      notify.success(`Импорт №${operation.id} завершён. Добавлено товаров: ${operation.importedCount}`);
      form.reset();
    } catch (failure) {
      setError(failure instanceof Error ? failure : new Error('Не удалось импортировать файл'));
    } finally {
      setUploading(false);
      setPage(1);
      setRefresh((current) => current + 1);
    }
  };

  const fields = error instanceof ApiError ? Object.entries(error.fieldErrors) : [];

  return (
    <>
      <h2 className="h3 mb-3">Импорт продукции</h2>
      <Card body className="mb-4">
        <Form onSubmit={upload}>
          <Form.Group controlId="importFile" className="mb-3">
            <Form.Label>Файл с товарами</Form.Label>
            <Form.Control name="file" type="file" accept=".json,application/json" required disabled={uploading} />
            <Form.Text>
              JSON в UTF-8, до 10 МиБ.{' '}
              <a href="import-example.json" download>Скачать пример</a>
            </Form.Text>
          </Form.Group>
          {error && (
            <Alert variant="danger">
              {error.message}
              {fields.length > 0 && (
                <ul className="mb-0 mt-2">
                  {fields.map(([field, message]) => <li key={field}><code>{field}</code> — {message}</li>)}
                </ul>
              )}
            </Alert>
          )}
          <Button type="submit" disabled={uploading}>
            {uploading ? 'Импортируем…' : 'Импортировать'}
          </Button>
        </Form>
      </Card>

      <div className="d-flex align-items-center gap-2 mb-3">
        <h3 className="h5 mb-0">История импорта</h3>
        {historyLoading && <Spinner size="sm" animation="border" role="status" aria-label="Загрузка истории" />}
      </div>
      <Card body>
        <Table responsive className="mb-0" aria-label="История импорта">
          <thead>
            <tr>
              <th scope="col">ID</th>
              <th scope="col">Статус</th>
              <th scope="col">Пользователь</th>
              <th scope="col">Добавлено товаров</th>
            </tr>
          </thead>
          <tbody>
            {data?.items.map((item) => (
              <tr key={item.id}>
                <td>{item.id}</td>
                <td>{item.status === 'SUCCESS' ? 'Успешно' : 'Ошибка'}</td>
                <td>{item.username}</td>
                <td>{item.importedCount ?? '—'}</td>
              </tr>
            ))}
            {!historyLoading && !data?.items.length && (
              <tr><td colSpan={4} className="text-center text-body-secondary">Операций пока нет</td></tr>
            )}
          </tbody>
        </Table>
        <Paginator
          page={page}
          size={size}
          total={data?.total ?? 0}
          onChange={(nextPage, nextSize) => {
            setPage(nextPage);
            setSize(nextSize);
          }}
        />
      </Card>
    </>
  );
}
