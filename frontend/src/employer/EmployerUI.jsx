import { DashboardPageHeader } from '../dashboard/DashboardUI';
export function EmployerPageHeader({title,page,children}){
  const descriptions={profile:'Cập nhật thông tin liên hệ của người phụ trách tuyển dụng.',company:'Giới thiệu doanh nghiệp và môi trường làm việc của bạn.',jobs:'Theo dõi các vị trí, cập nhật nội dung và quản lý thời hạn tuyển dụng.',applications:'Xem hồ sơ, tải CV và theo dõi tiến trình tuyển dụng.',notifications:'Các cập nhật dành riêng cho tài khoản nhà tuyển dụng.'};
  return <DashboardPageHeader title={title} description={descriptions[page]} className="ep-page-heading">{children}</DashboardPageHeader>;
}
